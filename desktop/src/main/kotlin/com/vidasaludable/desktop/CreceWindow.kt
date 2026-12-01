package com.vidasaludable.desktop

import java.awt.Dimension
import java.awt.image.BufferedImage
import javax.swing.JFrame
import javax.swing.SwingUtilities
import javax.swing.WindowConstants

/** Crece TV como programa aparte: su propia ventana, ícono y nombre en la barra de tareas. */
object CreceWindow {

    /** Ícono de Crece TV: pantalla con "reproducir" y un brote como antena (ver AppIcons). */
    val icon: BufferedImage by lazy { draw(64) }

    fun draw(size: Int): BufferedImage = AppIcons.image(AppIcons.App.CRECE_TV, size)

    private var frame: JFrame? = null

    private var panel: CrecePanel? = null

    fun open(search: String? = null) = SwingUtilities.invokeLater {
        val f = frame ?: JFrame("Crece TV").also { fr ->
            fr.iconImages = AppIcons.windowImages(AppIcons.App.CRECE_TV)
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
