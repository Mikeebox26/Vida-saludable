package com.vidasaludable.desktop

import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.Dimension
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.GraphicsEnvironment
import java.awt.RenderingHints
import java.awt.font.TextLayout
import java.awt.geom.AffineTransform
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

    const val HEIGHT = 74

    private var text = ""
    private var word = -1
    private var window: JWindow? = null
    private var timer: Timer? = null

    /** La franja de subtítulos dentro de Crece TV (debajo del video). */
    val strip: JComponent = object : JComponent() {
        init { preferredSize = Dimension(10, HEIGHT); isOpaque = false }
        override fun paintComponent(g: Graphics) = paintText(g as Graphics2D, width, height, text, word)
    }

    private val floatingView = object : JComponent() {
        override fun paintComponent(g: Graphics) = paintText(g as Graphics2D, width, height, text, word)
    }

    /** Se llama cuando cambia algo del reproductor (video, modo, posición). */
    fun update() = SwingUtilities.invokeLater {
        if (Player.playing && timer == null) timer = Timer(120) { tick() }.apply { start() }
        tick()
    }

    private fun tick() {
        val (now, w) = Player.subtitleWord()
        val changed = now != text || w != word
        text = now; word = w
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

    /** Colores para la palabra que se está diciendo; cambia de una frase a otra para que se vea vivo. */
    private val ACCENTS = listOf(Color(0xFF, 0xD8, 0x3B), Color(0x5E, 0xF2, 0x9A), Color(0x4F, 0xC3, 0xFF), Color(0xFF, 0x8A, 0x4C))

    /** Letra gruesa y redonda, como la de los videos cortos (Segoe UI Black si está). */
    private val family: String by lazy {
        val have = GraphicsEnvironment.getLocalGraphicsEnvironment().availableFontFamilyNames.toSet()
        listOf("Segoe UI Black", "Arial Black", Theme.FONT).first { it in have || it == Theme.FONT }
    }

    /**
     * Subtítulos propios: letras blancas gruesas con contorno negro y sombra, sin recuadro, centradas y hasta
     * dos líneas. La palabra que se está diciendo va en color.
     */
    private fun paintText(g: Graphics2D, w: Int, h: Int, t: String, current: Int) {
        if (t.isBlank()) return
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
        val style = if (family == Theme.FONT) Font.BOLD else Font.PLAIN
        var size = 25f
        var lines: List<String>
        while (true) {
            g.font = Font(family, style, size.toInt()).deriveFont(size)
            lines = wrap(t, g.fontMetrics, w - 32)
            if (lines.size <= 2 || size <= 13f) break
            size -= 1.5f
        }
        lines = lines.take(2)
        val fm = g.fontMetrics
        val lh = (fm.ascent + fm.descent * 0.6f).toInt()
        val total = lh * lines.size
        val accent = ACCENTS[(t.hashCode() and 0x7fffffff) % ACCENTS.size]
        val space = fm.stringWidth(" ")
        val outline = BasicStroke(maxOf(3f, size / 5f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        val frc = g.fontRenderContext
        var index = 0
        lines.forEachIndexed { li, line ->
            val words = line.split(' ').filter { it.isNotEmpty() }
            var x = ((w - fm.stringWidth(line)) / 2).toFloat()
            val y = ((h - total) / 2 + fm.ascent + li * lh).toFloat()
            for (wd in words) {
                val shape = TextLayout(wd, g.font, frc).getOutline(AffineTransform.getTranslateInstance(x.toDouble(), y.toDouble()))
                // Sombra suave, contorno negro y relleno.
                val shadow = AffineTransform.getTranslateInstance(1.5, size / 9.0).createTransformedShape(shape)
                g.color = Color(0, 0, 0, 110); g.stroke = outline; g.draw(shadow); g.fill(shadow)
                g.color = Color(0, 0, 0, 235); g.draw(shape)
                g.color = if (index == current) accent else Color.WHITE
                g.fill(shape)
                x += fm.stringWidth(wd) + space
                index++
            }
        }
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
