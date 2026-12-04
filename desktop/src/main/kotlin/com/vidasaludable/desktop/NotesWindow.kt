package com.vidasaludable.desktop

import java.awt.Dimension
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

    /** Ícono de Notas: hoja con renglones y lápiz (ver AppIcons). */
    fun draw(size: Int): BufferedImage = AppIcons.image(AppIcons.App.NOTAS, size)

    private var frame: JFrame? = null
    private var panel: NotesPanel? = null

    /** Abre Notas (en un día si se pide). */
    fun open(day: LocalDate? = null) = SwingUtilities.invokeLater {
        val f = frame ?: JFrame("Notas").also { fr ->
            fr.iconImages = AppIcons.windowImages(AppIcons.App.NOTAS)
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
