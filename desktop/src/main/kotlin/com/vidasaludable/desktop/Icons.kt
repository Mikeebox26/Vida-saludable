package com.vidasaludable.desktop

import java.awt.BasicStroke
import java.awt.Color
import java.awt.Component
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.geom.Arc2D
import java.awt.geom.Ellipse2D
import java.awt.geom.GeneralPath
import java.awt.geom.Line2D
import java.awt.geom.RoundRectangle2D
import javax.swing.Icon

/**
 * Íconos dibujados a mano (vectoriales). Windows no muestra los emojis en las ventanas de Java (salen
 * cuadritos), así que cada símbolo se dibuja: se ve nítido en cualquier tamaño.
 */
class Ico(val kind: Kind, private val size: Int = 18, private val color: Color = Color.WHITE) : Icon {

    enum class Kind {
        PLAY, STOP, MIC, SPARKLE, CLOSE, ALARM, PIN, STAR, CLOCK, LEAF, SEARCH, GEAR, LOCK, GLOBE, MONITOR,
        SHIELD, TIMER, CALENDAR, USER, CHECK, WARN, HAND, SEND, HOME, SUBTITLES, SCREEN, ARROW_RIGHT, BOT, PLUS, TRASH,
    }

    override fun getIconWidth() = size
    override fun getIconHeight() = size

    override fun paintIcon(c: Component?, g0: Graphics, x: Int, y: Int) {
        val g = g0.create() as Graphics2D
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
        g.translate(x, y)
        val s = size / 24f
        g.scale(s.toDouble(), s.toDouble())
        g.color = color
        g.stroke = BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        draw(g)
        g.dispose()
    }

    private fun path(vararg pts: Float, close: Boolean = false) = GeneralPath().apply {
        moveTo(pts[0], pts[1]); var i = 2
        while (i < pts.size) { lineTo(pts[i], pts[i + 1]); i += 2 }
        if (close) closePath()
    }

    /** Todo se dibuja en una cuadrícula de 24 × 24. */
    private fun draw(g: Graphics2D) {
        when (kind) {
            Kind.PLAY -> g.fill(path(7f, 4f, 20f, 12f, 7f, 20f, close = true))
            Kind.STOP -> g.fill(RoundRectangle2D.Float(5f, 5f, 14f, 14f, 3f, 3f))
            Kind.MIC -> {
                g.draw(RoundRectangle2D.Float(8.5f, 2.5f, 7f, 12f, 7f, 7f))
                g.draw(Arc2D.Float(5f, 6f, 14f, 12f, 180f, 180f, Arc2D.OPEN))
                g.draw(Line2D.Float(12f, 18f, 12f, 21.5f)); g.draw(Line2D.Float(8.5f, 21.5f, 15.5f, 21.5f))
            }
            Kind.SPARKLE -> {
                g.fill(path(12f, 2f, 14f, 10f, 22f, 12f, 14f, 14f, 12f, 22f, 10f, 14f, 2f, 12f, 10f, 10f, close = true))
                g.fill(path(19f, 2f, 19.8f, 4.2f, 22f, 5f, 19.8f, 5.8f, 19f, 8f, 18.2f, 5.8f, 16f, 5f, 18.2f, 4.2f, close = true))
            }
            Kind.CLOSE -> { g.draw(Line2D.Float(6f, 6f, 18f, 18f)); g.draw(Line2D.Float(18f, 6f, 6f, 18f)) }
            Kind.ALARM -> {
                g.draw(Ellipse2D.Float(4.5f, 5.5f, 15f, 15f))
                g.draw(path(12f, 9f, 12f, 13f, 15f, 15f))
                g.draw(Line2D.Float(3f, 5f, 6f, 2.5f)); g.draw(Line2D.Float(21f, 5f, 18f, 2.5f))
            }
            Kind.PIN -> {
                g.draw(path(12f, 22f, 6f, 13.5f).apply { quadTo(4f, 9f, 7f, 5f); quadTo(12f, 0f, 17f, 5f); quadTo(20f, 9f, 18f, 13.5f); closePath() })
                g.fill(Ellipse2D.Float(9.5f, 7f, 5f, 5f))
            }
            Kind.STAR -> g.fill(path(12f, 2.5f, 14.9f, 8.8f, 21.5f, 9.4f, 16.5f, 13.9f, 18f, 20.5f, 12f, 17f, 6f, 20.5f, 7.5f, 13.9f, 2.5f, 9.4f, 9.1f, 8.8f, close = true))
            Kind.CLOCK -> { g.draw(Ellipse2D.Float(3f, 3f, 18f, 18f)); g.draw(path(12f, 7f, 12f, 12f, 16f, 14f)) }
            Kind.LEAF -> {
                val p = GeneralPath(); p.moveTo(4f, 20f); p.curveTo(4f, 9f, 11f, 4f, 21f, 3f); p.curveTo(21f, 13f, 16f, 20f, 4f, 20f); p.closePath()
                g.fill(p)
                g.color = Color(0, 0, 0, 70); g.draw(Line2D.Float(5f, 19f, 15f, 9f))
            }
            Kind.SEARCH -> { g.draw(Ellipse2D.Float(3f, 3f, 13f, 13f)); g.stroke = BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND); g.draw(Line2D.Float(14.5f, 14.5f, 21f, 21f)) }
            Kind.GEAR -> {
                for (i in 0 until 8) {
                    val a = Math.toRadians(i * 45.0)
                    g.draw(Line2D.Float((12 + 6.5 * Math.cos(a)).toFloat(), (12 + 6.5 * Math.sin(a)).toFloat(), (12 + 10 * Math.cos(a)).toFloat(), (12 + 10 * Math.sin(a)).toFloat()))
                }
                g.draw(Ellipse2D.Float(5.5f, 5.5f, 13f, 13f)); g.fill(Ellipse2D.Float(9.5f, 9.5f, 5f, 5f))
            }
            Kind.LOCK -> { g.fill(RoundRectangle2D.Float(4.5f, 10.5f, 15f, 11f, 3f, 3f)); g.draw(Arc2D.Float(7.5f, 3f, 9f, 13f, 0f, 180f, Arc2D.OPEN)); g.draw(Line2D.Float(7.5f, 9.5f, 7.5f, 11f)); g.draw(Line2D.Float(16.5f, 9.5f, 16.5f, 11f)) }
            Kind.GLOBE -> { g.draw(Ellipse2D.Float(3f, 3f, 18f, 18f)); g.draw(Ellipse2D.Float(8f, 3f, 8f, 18f)); g.draw(Line2D.Float(3.5f, 12f, 20.5f, 12f)) }
            Kind.MONITOR -> { g.draw(RoundRectangle2D.Float(2.5f, 3.5f, 19f, 13f, 3f, 3f)); g.draw(Line2D.Float(12f, 16.5f, 12f, 20.5f)); g.draw(Line2D.Float(7.5f, 20.5f, 16.5f, 20.5f)) }
            Kind.SHIELD -> { g.draw(path(12f, 2.5f, 20f, 5.5f, 20f, 11f).apply { quadTo(20f, 18f, 12f, 21.5f); quadTo(4f, 18f, 4f, 11f); lineTo(4f, 5.5f); closePath() }); g.draw(path(8.5f, 12f, 11f, 14.5f, 15.5f, 9.5f)) }
            Kind.TIMER -> { g.draw(Ellipse2D.Float(4f, 5.5f, 16f, 16f)); g.draw(path(12f, 9.5f, 12f, 13.5f)); g.draw(Line2D.Float(9f, 2.5f, 15f, 2.5f)) }
            Kind.CALENDAR -> { g.draw(RoundRectangle2D.Float(3f, 4.5f, 18f, 16.5f, 3f, 3f)); g.draw(Line2D.Float(3.5f, 9.5f, 20.5f, 9.5f)); g.draw(Line2D.Float(8f, 2.5f, 8f, 6.5f)); g.draw(Line2D.Float(16f, 2.5f, 16f, 6.5f)); g.fill(RoundRectangle2D.Float(7f, 12.5f, 4f, 3.5f, 1f, 1f)) }
            Kind.USER -> { g.draw(Ellipse2D.Float(8f, 3f, 8f, 8f)); g.draw(Arc2D.Float(4f, 13f, 16f, 15f, 0f, 180f, Arc2D.OPEN)) }
            Kind.CHECK -> g.draw(path(4.5f, 12.5f, 9.5f, 17.5f, 19.5f, 6.5f))
            Kind.WARN -> { g.draw(path(12f, 3f, 22f, 20.5f, 2f, 20.5f, close = true)); g.draw(Line2D.Float(12f, 9.5f, 12f, 14f)); g.fill(Ellipse2D.Float(10.8f, 16f, 2.4f, 2.4f)) }
            Kind.HAND -> {
                // Mano señalando hacia la derecha.
                g.draw(path(3f, 11f, 3f, 19f, 13f, 19f).apply { quadTo(16f, 19f, 16f, 16.5f); lineTo(16f, 13f) })
                g.draw(path(3f, 11f, 8f, 11f, 10f, 7f, 21f, 7f)); g.draw(path(21f, 7f, 21f, 10.5f, 12f, 10.5f))
                g.draw(path(12f, 10.5f, 16f, 10.5f, 16f, 13f))
            }
            Kind.SEND -> g.fill(path(3f, 11f, 21f, 3f, 14f, 21f, 11.5f, 13.5f, close = true))
            Kind.HOME -> { g.draw(path(3f, 11.5f, 12f, 3.5f, 21f, 11.5f)); g.draw(path(5.5f, 10f, 5.5f, 20.5f, 18.5f, 20.5f, 18.5f, 10f)); g.draw(path(10f, 20.5f, 10f, 14.5f, 14f, 14.5f, 14f, 20.5f)) }
            Kind.SUBTITLES -> { g.draw(RoundRectangle2D.Float(2.5f, 5f, 19f, 14f, 3f, 3f)); g.draw(Line2D.Float(6f, 12.5f, 10f, 12.5f)); g.draw(Line2D.Float(12.5f, 12.5f, 18f, 12.5f)); g.draw(Line2D.Float(6f, 15.5f, 14f, 15.5f)) }
            Kind.SCREEN -> { g.draw(RoundRectangle2D.Float(2.5f, 4f, 19f, 13f, 3f, 3f)); g.draw(Ellipse2D.Float(9f, 7.5f, 6f, 6f)); g.draw(Line2D.Float(8f, 20.5f, 16f, 20.5f)) }
            Kind.ARROW_RIGHT -> { g.draw(Line2D.Float(4f, 12f, 19f, 12f)); g.draw(path(13f, 6f, 19f, 12f, 13f, 18f)) }
            Kind.BOT -> { g.draw(RoundRectangle2D.Float(4f, 7f, 16f, 13f, 5f, 5f)); g.fill(Ellipse2D.Float(8f, 11.5f, 3f, 3f)); g.fill(Ellipse2D.Float(13f, 11.5f, 3f, 3f)); g.draw(Line2D.Float(12f, 3f, 12f, 7f)) }
            Kind.PLUS -> { g.draw(Line2D.Float(12f, 5f, 12f, 19f)); g.draw(Line2D.Float(5f, 12f, 19f, 12f)) }
            Kind.TRASH -> { g.draw(Line2D.Float(4f, 6.5f, 20f, 6.5f)); g.draw(path(6.5f, 6.5f, 7.5f, 21f, 16.5f, 21f, 17.5f, 6.5f)); g.draw(path(9.5f, 6.5f, 9.5f, 3f, 14.5f, 3f, 14.5f, 6.5f)) }
        }
    }
}
