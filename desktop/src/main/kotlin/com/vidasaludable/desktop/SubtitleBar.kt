package com.vidasaludable.desktop

import java.awt.Color
import java.awt.Dimension
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.GraphicsEnvironment
import java.awt.RenderingHints
import java.awt.Window
import javax.swing.JComponent
import javax.swing.JWindow
import javax.swing.SwingUtilities
import javax.swing.Timer

/**
 * Los subtítulos de Crece TV se ven en el computador, no dentro del video: en una franja justo debajo del
 * reproductor. Dentro de la app es la franja de abajo de Crece TV; con la ventana emergente es una barra
 * aparte que va pegada debajo del mini reproductor y lo sigue si se mueve (sin taparlo).
 */
object SubtitleBar {

    const val HEIGHT = 66

    private var text = ""
    private var window: JWindow? = null
    private var timer: Timer? = null

    /** La franja de subtítulos dentro de Crece TV (debajo del video). */
    val strip: JComponent = object : JComponent() {
        init { preferredSize = Dimension(10, HEIGHT); isOpaque = false }
        override fun paintComponent(g: Graphics) = paintText(g as Graphics2D, width, height, text)
    }

    private val floatingView = object : JComponent() {
        override fun paintComponent(g: Graphics) = paintText(g as Graphics2D, width, height, text)
    }

    /** Se llama cuando cambia algo del reproductor (video, modo, posición). */
    fun update() = SwingUtilities.invokeLater {
        if (Player.playing && timer == null) timer = Timer(120) { tick() }.apply { start() }
        tick()
    }

    private fun tick() {
        val now = Player.subtitleNow()
        val changed = now != text
        text = now
        strip.isVisible = Player.playing && !Player.floating && Config.subtitles.isNotBlank()
        if (changed) strip.repaint()
        val r = Player.floatingBounds()
        if (r == null || !Player.playing || Config.subtitles.isBlank()) {
            window?.isVisible = false
        } else {
            val w = window ?: JWindow().also {
                it.background = Color(0, 0, 0, 0)
                it.isAlwaysOnTop = true
                it.type = Window.Type.UTILITY
                it.focusableWindowState = false
                it.contentPane = floatingView
                window = it
            }
            // Debajo del mini reproductor; si no cabe, lo más abajo posible de la pantalla.
            val screen = GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
            val ww = maxOf(r.width, 420)
            val x = (r.x + r.width / 2 - ww / 2).coerceIn(screen.x, screen.x + screen.width - ww)
            val y = minOf(r.y + r.height + 4, screen.y + screen.height - HEIGHT)
            if (w.x != x || w.y != y || w.width != ww) w.setBounds(x, y, ww, HEIGHT)
            if (!w.isVisible && text.isNotBlank()) w.isVisible = true
            if (text.isBlank() && w.isVisible) w.isVisible = false
            if (changed) floatingView.repaint()
        }
        if (!Player.playing) { timer?.stop(); timer = null; window?.isVisible = false }
    }

    /** Texto blanco sobre un recuadro oscuro, centrado, hasta dos líneas. */
    private fun paintText(g: Graphics2D, w: Int, h: Int, t: String) {
        if (t.isBlank()) return
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        var size = 20f
        var lines: List<String>
        while (true) {
            g.font = Theme.font(size, bold = true)
            lines = wrap(t, g.fontMetrics, w - 40)
            if (lines.size <= 2 || size <= 13f) break
            size -= 1.5f
        }
        lines = lines.take(2)
        val fm = g.fontMetrics
        val lh = fm.height
        val boxW = (lines.maxOf { fm.stringWidth(it) } + 28).coerceAtMost(w)
        val boxH = lh * lines.size + 12
        val bx = (w - boxW) / 2; val by = (h - boxH) / 2
        g.color = Color(0, 0, 0, 200)
        g.fillRoundRect(bx, by, boxW, boxH, 14, 14)
        g.color = Color.WHITE
        lines.forEachIndexed { i, line -> g.drawString(line, (w - fm.stringWidth(line)) / 2, by + 6 + fm.ascent + i * lh) }
    }

    private fun wrap(t: String, fm: java.awt.FontMetrics, max: Int): List<String> {
        val out = mutableListOf<String>()
        var line = ""
        for (word in t.split(' ')) {
            val next = if (line.isEmpty()) word else "$line $word"
            if (fm.stringWidth(next) > max && line.isNotEmpty()) { out += line; line = word } else line = next
        }
        if (line.isNotEmpty()) out += line
        return out
    }
}
