package com.vidasaludable.desktop

import java.awt.BasicStroke
import java.awt.Color
import java.awt.Cursor
import java.awt.Dimension
import java.awt.Font
import java.awt.GradientPaint
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.Insets
import java.awt.LayoutManager
import java.awt.RenderingHints
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import javax.swing.BorderFactory
import javax.swing.JButton
import javax.swing.JComponent
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.JTextArea
import javax.swing.JTextField
import javax.swing.UIManager
import javax.swing.border.AbstractBorder

/** Colores y piezas de la interfaz: verde salud, tarjetas blancas redondeadas y botones con color. */
object Theme {

    val GREEN = Color(0x2E, 0x7D, 0x5B)
    val GREEN_DARK = Color(0x17, 0x45, 0x37)
    val GREEN_LIGHT = Color(0xE3, 0xF3, 0xEA)
    val MINT = Color(0x4F, 0xC3, 0xA1)
    val BG = Color(0xF2, 0xF6, 0xF4)
    val CARD = Color.WHITE
    val TEXT = Color(0x1F, 0x2D, 0x27)
    val MUTED = Color(0x5F, 0x70, 0x68)
    val RED = Color(0xC6, 0x3D, 0x3D)
    val AMBER = Color(0xF2, 0xA9, 0x3B)
    val BLUE = Color(0x3B, 0x7D, 0xD8)
    val PURPLE = Color(0x7E, 0x57, 0xC2)
    val BORDER = Color(0xDC, 0xE6, 0xE1)

    /** Colores para los íconos de programas sin imagen propia. */
    val TILE_COLORS = listOf(GREEN, BLUE, PURPLE, Color(0xE0, 0x6C, 0x4F), Color(0x26, 0x9E, 0xB0), AMBER, Color(0xD8, 0x4E, 0x8A))

    const val FONT = "Segoe UI"

    fun install() {
        val base = Font(FONT, Font.PLAIN, 14)
        for (key in listOf("Label.font", "Button.font", "TextField.font", "TextArea.font", "Table.font", "TableHeader.font",
            "OptionPane.messageFont", "OptionPane.buttonFont", "CheckBox.font", "PasswordField.font", "ToolTip.font")) {
            UIManager.put(key, base)
        }
        UIManager.put("Panel.background", BG)
        UIManager.put("OptionPane.background", CARD)
        UIManager.put("Table.selectionBackground", GREEN_LIGHT)
        UIManager.put("Table.selectionForeground", TEXT)
    }

    fun font(size: Float, bold: Boolean = false) = Font(FONT, if (bold) Font.BOLD else Font.PLAIN, size.toInt()).deriveFont(size)

    enum class Kind(val bg: Color, val fg: Color) {
        PRIMARY(GREEN, Color.WHITE), SOFT(GREEN_LIGHT, GREEN_DARK), DANGER(RED, Color.WHITE), WARN(AMBER, Color(0x3A, 0x26, 0x00)),
        BLUE(Theme.BLUE, Color.WHITE)
    }

    /** Botón redondeado con color que se aclara al pasar el ratón. */
    fun button(text: String, kind: Kind = Kind.PRIMARY, icon: Ico.Kind? = null, action: () -> Unit = {}): JButton = object : JButton(text) {
        var hover = false
        init {
            isContentAreaFilled = false; isFocusPainted = false; isBorderPainted = false; isOpaque = false
            foreground = kind.fg
            background = kind.bg
            if (icon != null) { this.icon = Ico(icon, 16, kind.fg); iconTextGap = 8 }
            font = font(14f, bold = true)
            margin = Insets(9, 18, 9, 18)
            cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
            addMouseListener(object : MouseAdapter() {
                override fun mouseEntered(e: MouseEvent) { hover = true; repaint() }
                override fun mouseExited(e: MouseEvent) { hover = false; repaint() }
            })
            addActionListener { action() }
        }
        override fun paintComponent(g: Graphics) {
            val g2 = g.create() as Graphics2D
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g2.color = when {
                !isEnabled -> Color(0xC9, 0xD3, 0xCE)
                hover -> background.brighter()
                else -> background
            }
            g2.fillRoundRect(0, 0, width, height, 18, 18)
            g2.dispose()
            super.paintComponent(g)
        }
    }

    /** Tarjeta blanca redondeada. */
    open class Card(layout: LayoutManager? = null, private val fill: Color = CARD) : JPanel(layout) {
        init {
            isOpaque = false
            border = BorderFactory.createEmptyBorder(16, 18, 16, 18)
        }
        override fun paintComponent(g: Graphics) {
            val g2 = g.create() as Graphics2D
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g2.color = fill
            g2.fillRoundRect(0, 0, width - 1, height - 1, 20, 20)
            g2.color = BORDER
            g2.stroke = BasicStroke(1f)
            g2.drawRoundRect(0, 0, width - 1, height - 1, 20, 20)
            g2.dispose()
            super.paintComponent(g)
        }
    }

    /** Franja con degradado verde para los encabezados. */
    open class Banner(layout: LayoutManager? = null, private val from: Color = GREEN, private val to: Color = GREEN_DARK) : JPanel(layout) {
        init { isOpaque = false; border = BorderFactory.createEmptyBorder(22, 26, 22, 26) }
        override fun paintComponent(g: Graphics) {
            val g2 = g.create() as Graphics2D
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g2.paint = GradientPaint(0f, 0f, from, width.toFloat(), height.toFloat(), to)
            g2.fillRoundRect(0, 0, width, height, 24, 24)
            g2.dispose()
            super.paintComponent(g)
        }
    }

    fun title(t: String, size: Float = 22f, color: Color = TEXT) = JLabel(t).apply {
        font = font(size, bold = true); foreground = color
        border = BorderFactory.createEmptyBorder(4, 0, 8, 0)
        alignmentX = 0f
    }

    fun label(t: String, size: Float = 14f, color: Color = TEXT, bold: Boolean = false, icon: Ico.Kind? = null) = JLabel(t).apply {
        font = font(size, bold); foreground = color; alignmentX = 0f
        if (icon != null) { this.icon = Ico(icon, (size * 1.15f).toInt(), color); iconTextGap = (size / 2).toInt() }
    }

    fun text(t: String, color: Color = MUTED) = JTextArea(t).apply {
        isEditable = false; lineWrap = true; wrapStyleWord = true; isOpaque = false
        foreground = color; font = font(14f)
        border = BorderFactory.createEmptyBorder(2, 0, 8, 0)
        alignmentX = 0f
    }

    fun field(text: String, columns: Int = 40) = JTextField(text, columns).apply {
        font = font(14f)
        border = BorderFactory.createCompoundBorder(RoundBorder(BORDER), BorderFactory.createEmptyBorder(6, 10, 6, 10))
        maximumSize = Dimension(Int.MAX_VALUE, preferredSize.height + 6)
        alignmentX = 0f
    }

    class RoundBorder(private val color: Color) : AbstractBorder() {
        override fun paintBorder(c: java.awt.Component, g: Graphics, x: Int, y: Int, w: Int, h: Int) {
            val g2 = g.create() as Graphics2D
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g2.color = color
            g2.drawRoundRect(x, y, w - 1, h - 1, 12, 12)
            g2.dispose()
        }
        override fun getBorderInsets(c: java.awt.Component) = Insets(2, 2, 2, 2)
    }

    /** Separación vertical. */
    fun gap(h: Int = 12): JComponent = javax.swing.Box.createVerticalStrut(h) as JComponent
}
