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

/**
 * Colores y piezas de la interfaz. El color principal se elige en Configuración (verde por defecto) y hay
 * modo oscuro. Los nombres (GREEN, GREEN_DARK…) se mantienen, pero toman los colores del tema elegido.
 */
object Theme {

    /** Temas de color: nombre → (principal, oscuro, claro, acento). */
    class Palette(val name: String, val main: Color, val dark: Color, val light: Color, val accent: Color)

    val PALETTES = listOf(
        Palette("Verde", Color(0x2E, 0x7D, 0x5B), Color(0x17, 0x45, 0x37), Color(0xE3, 0xF3, 0xEA), Color(0x4F, 0xC3, 0xA1)),
        Palette("Azul", Color(0x2F, 0x6F, 0xC6), Color(0x16, 0x35, 0x66), Color(0xE2, 0xEC, 0xFA), Color(0x5A, 0xB0, 0xF0)),
        Palette("Morado", Color(0x6F, 0x4C, 0xC0), Color(0x37, 0x22, 0x6E), Color(0xEC, 0xE6, 0xFA), Color(0xA9, 0x8B, 0xF5)),
        Palette("Turquesa", Color(0x13, 0x8D, 0x90), Color(0x0B, 0x47, 0x4A), Color(0xDF, 0xF4, 0xF4), Color(0x4F, 0xD1, 0xC5)),
        Palette("Naranja", Color(0xD3, 0x6A, 0x2C), Color(0x6E, 0x32, 0x10), Color(0xFC, 0xEB, 0xDF), Color(0xF5, 0xA6, 0x5B)),
        Palette("Rosado", Color(0xC2, 0x3F, 0x7A), Color(0x63, 0x1A, 0x3B), Color(0xFA, 0xE3, 0xEE), Color(0xF0, 0x7F, 0xB2)),
        Palette("Grafito", Color(0x4A, 0x55, 0x63), Color(0x22, 0x28, 0x30), Color(0xE7, 0xEA, 0xEE), Color(0x8A, 0x9B, 0xB0)),
    )

    private val pal = PALETTES.firstOrNull { it.name == Config.themeName } ?: PALETTES[0]
    val dark = Config.darkMode

    val GREEN: Color = pal.main
    val GREEN_DARK: Color = if (dark) pal.accent else pal.dark
    val GREEN_LIGHT: Color = if (dark) mix(pal.main, Color(0x1B, 0x22, 0x2A), 0.72) else pal.light
    val MINT: Color = pal.accent
    /** Tono oscuro del tema (igual en modo claro y oscuro): menú lateral, escritorio, alarmas. */
    val DEEP: Color = pal.dark
    val DEEPEST: Color = mix(pal.dark, Color.BLACK, 0.45)
    val HOVER: Color = mix(pal.dark, pal.main, 0.35)
    val BG: Color = if (dark) Color(0x12, 0x17, 0x1D) else mix(pal.light, Color.WHITE, 0.45)
    val CARD: Color = if (dark) Color(0x1C, 0x23, 0x2B) else Color.WHITE
    val TEXT: Color = if (dark) Color(0xE6, 0xEC, 0xF1) else Color(0x1F, 0x2D, 0x27)
    val MUTED: Color = if (dark) Color(0x9A, 0xA8, 0xB4) else Color(0x5F, 0x70, 0x68)
    val RED = Color(0xC6, 0x3D, 0x3D)
    val AMBER = Color(0xF2, 0xA9, 0x3B)
    val BLUE = Color(0x3B, 0x7D, 0xD8)
    val PURPLE = Color(0x7E, 0x57, 0xC2)
    val BORDER: Color = if (dark) Color(0x2C, 0x36, 0x41) else mix(pal.light, Color(0xB8, 0xC4, 0xBE), 0.45)

    private fun mix(a: Color, b: Color, t: Double) = Color(
        (a.red + (b.red - a.red) * t).toInt(), (a.green + (b.green - a.green) * t).toInt(), (a.blue + (b.blue - a.blue) * t).toInt())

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
        for (k in listOf("Label.foreground", "CheckBox.foreground", "RadioButton.foreground", "OptionPane.messageForeground", "TitledBorder.titleColor"))
            UIManager.put(k, TEXT)
        if (dark) {
            for (k in listOf("TextField", "PasswordField", "TextArea", "Table", "List", "ComboBox", "Spinner", "EditorPane", "FormattedTextField")) {
                UIManager.put("$k.background", CARD); UIManager.put("$k.foreground", TEXT); UIManager.put("$k.caretForeground", TEXT)
            }
            for (k in listOf("Viewport.background", "ScrollPane.background", "OptionPane.background", "CheckBox.background", "RadioButton.background",
                "TableHeader.background", "MenuBar.background", "PopupMenu.background", "Menu.background", "MenuItem.background", "ToolTip.background"))
                UIManager.put(k, CARD)
            for (k in listOf("TableHeader.foreground", "Menu.foreground", "MenuItem.foreground", "ToolTip.foreground")) UIManager.put(k, TEXT)
            UIManager.put("Table.gridColor", BORDER)
        }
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
        background = CARD; foreground = TEXT; caretColor = TEXT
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
