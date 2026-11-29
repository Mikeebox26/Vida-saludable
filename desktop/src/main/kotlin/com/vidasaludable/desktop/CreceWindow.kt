package com.vidasaludable.desktop

import java.awt.Color
import java.awt.Dimension
import java.awt.GradientPaint
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import javax.swing.JFrame
import javax.swing.SwingUtilities
import javax.swing.WindowConstants

/** Crece TV como programa aparte: su propia ventana, ícono y nombre en la barra de tareas. */
object CreceWindow {

    /** Ícono de Crece TV: cuadro morado-azul con una hoja y el triángulo de reproducir. */
    val icon: BufferedImage by lazy { draw(64) }

    fun draw(size: Int): BufferedImage {
        val img = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.paint = GradientPaint(0f, 0f, Theme.PURPLE, size.toFloat(), size.toFloat(), Color(0x2A, 0x6F, 0x97))
        g.fillRoundRect(0, 0, size, size, size / 4, size / 4)
        g.color = Color.WHITE
        val s = size / 64f
        g.fillPolygon(intArrayOf((24 * s).toInt(), (24 * s).toInt(), (46 * s).toInt()), intArrayOf((18 * s).toInt(), (46 * s).toInt(), (32 * s).toInt()), 3)
        g.color = Theme.MINT
        g.fillOval((40 * s).toInt(), (8 * s).toInt(), (16 * s).toInt(), (10 * s).toInt())
        g.dispose()
        return img
    }

    private var frame: JFrame? = null

    private var panel: CrecePanel? = null

    fun open(search: String? = null) = SwingUtilities.invokeLater {
        val f = frame ?: JFrame("Crece TV").also { fr ->
            fr.iconImages = listOf(draw(16), draw(32), draw(64))
            fr.defaultCloseOperation = WindowConstants.HIDE_ON_CLOSE
            // Al cerrar Crece TV se cierra el video, salvo que esté en ventana emergente.
            fr.addWindowListener(object : java.awt.event.WindowAdapter() {
                override fun windowClosing(e: java.awt.event.WindowEvent) { if (!Player.floating) Player.close() }
            })
            fr.contentPane = CrecePanel().apply { background = Theme.BG; isOpaque = true; panel = this }
            fr.minimumSize = Dimension(980, 680)
            fr.setSize(1180, 780)
            fr.setLocationRelativeTo(null)
            frame = fr
        }
        f.isVisible = true
        if (f.extendedState and JFrame.ICONIFIED != 0) f.extendedState = JFrame.NORMAL
        f.toFront()
        f.requestFocus()
        if (!search.isNullOrBlank()) panel?.searchFor(search)
    }
}
