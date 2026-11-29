package com.vidasaludable.desktop

import com.vidasaludable.app.Shared
import java.awt.Color
import java.awt.Font
import java.awt.GraphicsEnvironment
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.swing.BorderFactory
import javax.swing.BoxLayout
import javax.swing.JButton
import javax.swing.JFrame
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.SwingConstants
import javax.swing.SwingUtilities
import javax.swing.Timer
import javax.swing.WindowConstants

/**
 * Alarma de la agenda a pantalla completa, encima de todo, con voz. El check se habilita a los 2 minutos
 * (Shared.EVENT_WAIT_MS, igual que en el celular) y la voz lo recuerda cada 3 minutos hasta marcarlo.
 */
object AlarmWindow {

    private val HOUR = DateTimeFormatter.ofPattern("h:mm a")

    fun open(e: Ics.Event) = SwingUtilities.invokeLater {
        val f = JFrame("Vida Saludable: ${e.title}")
        f.isUndecorated = true
        f.isAlwaysOnTop = true
        f.defaultCloseOperation = WindowConstants.DO_NOTHING_ON_CLOSE
        f.bounds = GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice.defaultConfiguration.bounds

        val panel = JPanel()
        panel.background = Color(0x1F, 0x4E, 0x3D)
        panel.layout = BoxLayout(panel, BoxLayout.Y_AXIS)
        panel.border = BorderFactory.createEmptyBorder(100, 80, 80, 80)
        fun label(text: String, size: Float, color: Color = Color.WHITE) = JLabel(
            "<html><div style='text-align:center;width:800px'>" + esc(text) + "</div></html>", SwingConstants.CENTER,
        ).apply {
            foreground = color; font = font.deriveFont(Font.PLAIN, size); alignmentX = 0.5f
            border = BorderFactory.createEmptyBorder(12, 0, 12, 0)
        }
        val start = e.begin.atZone(ZoneId.systemDefault())
        val end = e.end.atZone(ZoneId.systemDefault())
        panel.add(label("Es hora de", 26f, Color(0xBF, 0xE8, 0xCF)).apply { icon = Ico(Ico.Kind.ALARM, 30, Color(0xBF, 0xE8, 0xCF)); iconTextGap = 12 })
        panel.add(label(e.title, 44f))
        panel.add(label("${HOUR.format(start)} – ${HOUR.format(end)}" + if (e.location.isNotBlank()) "  ·  ${e.location}" else "", 20f))
        if (e.description.isNotBlank()) panel.add(label(e.description.take(300), 16f, Color(0xDD, 0xEE, 0xE4)))
        panel.add(label("“${Shared.QUOTES.random()}”", 20f, Color(0xA8, 0xE6, 0xB0)))

        val done = JButton().apply {
            font = font.deriveFont(Font.BOLD, 22f); alignmentX = 0.5f; isEnabled = false
        }
        val pinExit = JButton("Cerrar con PIN").apply { alignmentX = 0.5f }
        panel.add(done)
        panel.add(javax.swing.Box.createVerticalStrut(20))
        panel.add(pinExit)
        f.contentPane = panel

        val opened = System.currentTimeMillis()
        Voice.say("Hola. Es hora de: ${e.title}.")
        var lastVoice = opened
        lateinit var timer: Timer
        fun close() { timer.stop(); f.dispose() }
        timer = Timer(1000) {
            val passed = System.currentTimeMillis() - opened
            val left = (Shared.EVENT_WAIT_MS - passed).coerceAtLeast(0) / 1000
            if (left > 0) done.text = "Listo, lo estoy haciendo (en ${left / 60}:${"%02d".format(left % 60)})"
            else { done.text = "Listo, lo estoy haciendo"; done.icon = Ico(Ico.Kind.CHECK, 18, Color.WHITE); done.isEnabled = true }
            if (System.currentTimeMillis() - lastVoice >= Shared.REMIND_MS) {
                lastVoice = System.currentTimeMillis()
                Voice.say("Recuerda: ${e.title}.")
            }
            // Que no quede escondida detrás de otro programa.
            if (!f.isFocused) { f.toFront(); f.isAlwaysOnTop = true }
        }
        done.addActionListener { close() }
        pinExit.addActionListener { if (Pin.ask(f, "PIN para cerrar la alarma")) close() }
        timer.start()
        f.isVisible = true
        f.toFront()
    }

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\n", "<br>")
}
