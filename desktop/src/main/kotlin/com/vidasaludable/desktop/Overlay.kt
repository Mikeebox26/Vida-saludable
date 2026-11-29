package com.vidasaludable.desktop

import com.vidasaludable.app.Shared
import java.awt.Color
import java.awt.Font
import java.awt.GraphicsEnvironment
import javax.swing.BorderFactory
import javax.swing.BoxLayout
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.JWindow
import javax.swing.SwingConstants
import javax.swing.SwingUtilities
import javax.swing.Timer

/** Pantalla gris con candado y frase de éxito que cambia, encima de todo (como en el celular). */
object Overlay {

    private var window: JWindow? = null
    private var hideTimer: Timer? = null
    private var quoteTimer: Timer? = null

    fun show(title: String, detail: String, seconds: Int = 5) = SwingUtilities.invokeLater {
        val w = window ?: build().also { window = it }
        val panel = w.contentPane as JPanel
        (panel.getClientProperty("title") as JLabel).text = html(title, 30)
        (panel.getClientProperty("detail") as JLabel).text = html(detail, 18)
        val quote = panel.getClientProperty("quote") as JLabel
        var i = Shared.QUOTES.indices.random()
        quote.text = html("“${Shared.QUOTES[i]}”", 22)
        quoteTimer?.stop()
        quoteTimer = Timer(6000) { i++; quote.text = html("“${Shared.QUOTES[i % Shared.QUOTES.size]}”", 22) }.apply { start() }
        w.bounds = GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice.defaultConfiguration.bounds
        w.isAlwaysOnTop = true
        w.isVisible = true
        w.toFront()
        hideTimer?.stop()
        hideTimer = Timer(seconds * 1000) { w.isVisible = false; quoteTimer?.stop() }.apply { isRepeats = false; start() }
    }

    private fun build(): JWindow {
        val w = JWindow()
        val panel = JPanel()
        panel.background = Color(0x3A, 0x3D, 0x40)
        panel.layout = BoxLayout(panel, BoxLayout.Y_AXIS)
        panel.border = BorderFactory.createEmptyBorder(120, 80, 80, 80)
        fun label(size: Float, color: Color) = JLabel("", SwingConstants.CENTER).apply {
            foreground = color
            font = font.deriveFont(Font.PLAIN, size)
            alignmentX = 0.5f
            border = BorderFactory.createEmptyBorder(16, 0, 16, 0)
        }
        val lock = label(96f, Color.WHITE).apply { icon = Ico(Ico.Kind.LOCK, 96, Color.WHITE) }
        val title = label(30f, Color.WHITE)
        val detail = label(18f, Color(0xCF, 0xD3, 0xD6))
        val quote = label(22f, Color(0xA8, 0xE6, 0xB0))
        listOf(lock, title, detail, quote).forEach { panel.add(it) }
        panel.putClientProperty("title", title)
        panel.putClientProperty("detail", detail)
        panel.putClientProperty("quote", quote)
        // Clics y teclas caen en esta ventana, no en el programa de atrás.
        w.contentPane = panel
        return w
    }

    private fun html(text: String, size: Int) =
        "<html><div style='text-align:center;width:700px;font-size:${size}pt'>" +
            text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;") + "</div></html>"
}
