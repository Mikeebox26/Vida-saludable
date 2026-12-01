package com.vidasaludable.desktop

import java.awt.BasicStroke
import java.awt.Color
import java.awt.Dimension
import java.awt.GradientPaint
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.time.LocalDate
import javax.swing.JFrame
import javax.swing.SwingUtilities
import javax.swing.WindowConstants

/**
 * Notas como aplicación propia dentro de Vida Saludable (igual que Crece TV): su ventana, su ícono en el
 * escritorio y su nombre en la barra de tareas. El asistente puede abrirla y usar sus notas.
 */
object NotesWindow {

    /** Ícono: libreta amarilla con renglones y un check verde. */
    fun draw(size: Int): BufferedImage {
        val img = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        val s = size / 64f
        g.paint = GradientPaint(0f, 0f, Color(0xFF, 0xD5, 0x4F), size.toFloat(), size.toFloat(), Color(0xF5, 0x9E, 0x0B))
        g.fillRoundRect(0, 0, size, size, size / 4, size / 4)
        g.color = Color.WHITE
        g.fillRoundRect((14 * s).toInt(), (10 * s).toInt(), (36 * s).toInt(), (44 * s).toInt(), (6 * s).toInt(), (6 * s).toInt())
        g.color = Color(0xB0, 0xB8, 0xC4)
        g.stroke = BasicStroke(maxOf(1f, 2.2f * s))
        for (y in listOf(22, 30, 38, 46)) g.drawLine((20 * s).toInt(), (y * s).toInt(), (44 * s).toInt(), (y * s).toInt())
        g.color = Color(0x2E, 0x9E, 0x5B)
        g.stroke = BasicStroke(maxOf(1.5f, 4f * s), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        g.drawPolyline(intArrayOf((36 * s).toInt(), (43 * s).toInt(), (56 * s).toInt()), intArrayOf((44 * s).toInt(), (51 * s).toInt(), (36 * s).toInt()), 3)
        g.dispose()
        return img
    }

    private var frame: JFrame? = null
    private var panel: NotesPanel? = null

    /** Abre Notas (en un día si se pide). */
    fun open(day: LocalDate? = null) = SwingUtilities.invokeLater {
        val f = frame ?: JFrame("Notas").also { fr ->
            fr.iconImages = listOf(draw(16), draw(32), draw(64))
            fr.defaultCloseOperation = WindowConstants.HIDE_ON_CLOSE
            fr.contentPane = NotesPanel().apply { background = Theme.BG; isOpaque = true; panel = this }
            fr.minimumSize = Dimension(640, 560)
            fr.setSize(820, 760)
            fr.setLocationRelativeTo(null)
            frame = fr
        }
        if (day != null) panel?.showDay(day) else panel?.reload()
        f.isVisible = true
        if (f.extendedState and JFrame.ICONIFIED != 0) f.extendedState = JFrame.NORMAL
        f.toFront()
        f.requestFocus()
    }
}
