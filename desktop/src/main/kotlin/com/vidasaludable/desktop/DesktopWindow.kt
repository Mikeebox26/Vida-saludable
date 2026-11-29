package com.vidasaludable.desktop

import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinDef
import com.sun.jna.platform.win32.WinUser
import java.awt.AlphaComposite
import java.awt.BorderLayout
import java.awt.Color
import java.awt.Cursor
import java.awt.Dimension
import java.awt.GradientPaint
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.GraphicsEnvironment
import java.awt.Image
import java.awt.RenderingHints
import java.awt.Window
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.io.File
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.imageio.ImageIO
import javax.swing.BorderFactory
import javax.swing.BoxLayout
import javax.swing.Icon
import javax.swing.JFrame
import javax.swing.JMenuItem
import javax.swing.JPanel
import javax.swing.JPopupMenu
import javax.swing.SwingUtilities
import javax.swing.Timer

/**
 * Escritorio Vida Saludable: al encender el computador tapa el escritorio de Windows (la barra de tareas queda
 * igual) con íconos solo de programas, sin archivos ni carpetas, y el calendario con la hora a la derecha.
 * Se queda detrás de los programas abiertos, como el escritorio normal.
 */
class DesktopWindow(private val openSettings: () -> Unit) : JFrame("Escritorio Vida Saludable") {

    private val wallpaper: Image? = wallpaperImage()
    private val iconsArea = JPanel(null).apply { isOpaque = false }
    private val clock = Theme.label("", 44f, Color.WHITE, bold = true)
    private val greeting = Theme.label("", 17f, Color(0xE6, 0xF2, 0xEC))
    private val research = Theme.label("", 14f, Color(0x3A, 0x26, 0x00), bold = true)
    private val researchBox = Theme.Card(BorderLayout(), Theme.AMBER).apply { add(research); border = BorderFactory.createEmptyBorder(8, 14, 8, 14) }
    private var selected: DesktopIcon? = null

    /** Un ícono del escritorio. */
    private class Item(val name: String, val icon: () -> Icon?, val image: Image?, val color: Color, val locked: () -> Boolean, val open: () -> Unit)

    private var items: List<Item> = emptyList()

    init {
        isUndecorated = true
        type = Window.Type.UTILITY // sin botón en la barra de tareas
        iconImage = Tray.icon
        defaultCloseOperation = DO_NOTHING_ON_CLOSE
        val bg = object : JPanel(BorderLayout()) {
            override fun paintComponent(g: Graphics) {
                val g2 = g as Graphics2D
                g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
                val img = wallpaper
                if (img != null) {
                    // Cubrir toda la pantalla sin deformar.
                    val sc = maxOf(width.toDouble() / img.getWidth(null), height.toDouble() / img.getHeight(null))
                    val w = (img.getWidth(null) * sc).toInt(); val h = (img.getHeight(null) * sc).toInt()
                    g2.drawImage(img, (width - w) / 2, (height - h) / 2, w, h, null)
                    g2.color = Color(0, 0, 0, 70); g2.fillRect(0, 0, width, height)
                } else {
                    g2.paint = GradientPaint(0f, 0f, Color(0x0F, 0x3B, 0x2F), width.toFloat(), height.toFloat(), Color(0x0B, 0x1F, 0x2E))
                    g2.fillRect(0, 0, width, height)
                    g2.color = Color(255, 255, 255, 10)
                    g2.fillOval(width - 700, -300, 1000, 1000)
                    g2.fillOval(-200, height - 300, 600, 600)
                }
            }
        }
        bg.border = BorderFactory.createEmptyBorder(16, 16, 16, 20)
        bg.add(iconsArea, BorderLayout.CENTER)

        val right = JPanel().apply { isOpaque = false; layout = BoxLayout(this, BoxLayout.Y_AXIS); preferredSize = Dimension(340, 0) }
        clock.alignmentX = 0f; greeting.alignmentX = 0f
        right.add(clock); right.add(greeting); right.add(Theme.gap(12))
        val cal = CalendarWidget().apply { alignmentX = 0f; maximumSize = Dimension(340, 620) }
        right.add(cal)
        bg.add(right, BorderLayout.EAST)
        val top = JPanel(java.awt.FlowLayout(java.awt.FlowLayout.CENTER)).apply { isOpaque = false; add(researchBox) }
        bg.add(top, BorderLayout.NORTH)
        contentPane = bg

        iconsArea.addComponentListener(object : java.awt.event.ComponentAdapter() {
            override fun componentResized(e: java.awt.event.ComponentEvent) = layoutIcons()
        })
        val menu = JPopupMenu().apply {
            add(JMenuItem("Abrir Vida Saludable (ajustes)").apply { addActionListener { openSettings() } })
            add(JMenuItem("Abrir Crece TV").apply { addActionListener { CreceWindow.open() } })
            add(JMenuItem("Actualizar íconos").apply { addActionListener { reload() } })
        }
        iconsArea.componentPopupMenu = menu
        bg.componentPopupMenu = menu
        iconsArea.addMouseListener(object : MouseAdapter() {
            override fun mousePressed(e: MouseEvent) { select(null) }
        })
        addWindowListener(object : WindowAdapter() {
            override fun windowActivated(e: WindowEvent) { Timer(250) { sendToBack() }.apply { isRepeats = false; start() } }
        })
        Timer(1000) { tick() }.start()
        tick()
        reload()
    }

    fun showDesktop() {
        bounds = GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
        isVisible = true
        sendToBack()
    }

    private fun tick() {
        val now = LocalTime.now()
        clock.text = now.format(DateTimeFormatter.ofPattern("h:mm a", Locale.forLanguageTag("es")))
        greeting.text = (when (now.hour) { in 5..11 -> "Buenos días"; in 12..18 -> "Buenas tardes"; else -> "Buenas noches" }) + " · " +
            java.time.LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", Locale.forLanguageTag("es")))
        val r = Config.researchMode && Config.protectionOn
        research.text = "🔒 Modo investigación hasta la medianoche: solo navegador (sin entretenimiento), estudio y llamadas"
        if (researchBox.isVisible != r) { researchBox.isVisible = r; iconsArea.repaint() }
    }

    fun reload() {
        Thread {
            val shortcuts = try { Apps.loadDesktop() } catch (e: Exception) { Log.w("escritorio: ${e.message}"); emptyList() }
            val list = mutableListOf(
                Item("Vida Saludable", { null }, Tray.icon, Theme.GREEN, { false }) { openSettings() },
                Item("Crece TV", { null }, CreceWindow.draw(48), Theme.PURPLE, { Config.researchMode && Config.protectionOn }) {
                    CreceWindow.open()
                },
            )
            for (s in shortcuts) {
                if (s.isYoutube) continue // YouTube se reemplaza por Crece TV
                list += Item(s.name, { s.icon }, null, Theme.TILE_COLORS[Math.floorMod(s.name.hashCode(), Theme.TILE_COLORS.size)],
                    { Apps.blocked(s) }) { Apps.open(s) }
            }
            list += Item("Todos los programas", { null }, null, Theme.BLUE, { false }) { AllPrograms.open() }
            SwingUtilities.invokeLater { items = list; layoutIcons() }
        }.start()
    }

    /** Íconos en columnas de arriba hacia abajo, como el escritorio de Windows. */
    private fun layoutIcons() {
        iconsArea.removeAll()
        val cellW = 96; val cellH = 112
        val rows = maxOf(1, (iconsArea.height - 8) / cellH)
        items.forEachIndexed { i, item ->
            val c = DesktopIcon(item)
            c.setBounds((i / rows) * cellW, (i % rows) * cellH, cellW - 6, cellH - 6)
            iconsArea.add(c)
        }
        iconsArea.revalidate(); iconsArea.repaint()
    }

    private fun select(icon: DesktopIcon?) {
        selected?.repaint()
        selected = icon
        icon?.repaint()
    }

    private inner class DesktopIcon(val item: Item) : JPanel(null) {
        private var hover = false
        init {
            isOpaque = false
            cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
            toolTipText = item.name
            addMouseListener(object : MouseAdapter() {
                override fun mouseEntered(e: MouseEvent) { hover = true; repaint() }
                override fun mouseExited(e: MouseEvent) { hover = false; repaint() }
                override fun mousePressed(e: MouseEvent) { select(this@DesktopIcon) }
                override fun mouseClicked(e: MouseEvent) {
                    if (e.clickCount == 2 && SwingUtilities.isLeftMouseButton(e)) {
                        if (item.locked()) Overlay.show("Modo investigación hasta la medianoche", "${item.name} está bloqueado por hoy.")
                        else item.open()
                    }
                }
            })
        }

        override fun paintComponent(g: Graphics) {
            val g2 = g.create() as Graphics2D
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
            if (hover || selected === this) {
                g2.color = Color(255, 255, 255, if (selected === this) 70 else 40)
                g2.fillRoundRect(0, 0, width, height, 10, 10)
            }
            val locked = item.locked()
            val s = 52
            val x = (width - s) / 2; val y = 8
            if (locked) g2.composite = AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.45f)
            val icon = item.icon()
            when {
                item.image != null -> g2.drawImage(item.image, x, y, s, s, null)
                icon != null -> icon.paintIcon(this, g2, x + (s - icon.iconWidth) / 2, y + (s - icon.iconHeight) / 2)
                else -> {
                    g2.color = item.color
                    g2.fillRoundRect(x, y, s, s, 14, 14)
                    g2.color = Color.WHITE
                    g2.font = Theme.font(22f, bold = true)
                    val t = if (item.name == "Todos los programas") "⋯" else item.name.take(1).uppercase()
                    val fm = g2.fontMetrics
                    g2.drawString(t, x + (s - fm.stringWidth(t)) / 2, y + (s + fm.ascent - fm.descent) / 2)
                }
            }
            g2.composite = AlphaComposite.SrcOver
            if (locked) { g2.font = Theme.font(18f); g2.color = Color.WHITE; g2.drawString("🔒", x + s - 14, y + s) }
            // Nombre en blanco con sombra, hasta dos líneas.
            g2.font = Theme.font(12.5f)
            val fm = g2.fontMetrics
            val lines = wrap(item.name, fm, width - 6).take(2)
            lines.forEachIndexed { i, line ->
                val tx = (width - fm.stringWidth(line)) / 2
                val ty = y + s + 18 + i * (fm.height - 2)
                g2.color = Color(0, 0, 0, 170); g2.drawString(line, tx + 1, ty + 1)
                g2.color = Color.WHITE; g2.drawString(line, tx, ty)
            }
            g2.dispose()
        }

        private fun wrap(text: String, fm: java.awt.FontMetrics, max: Int): List<String> {
            val out = mutableListOf<String>()
            var cur = ""
            for (w in text.split(' ')) {
                val t = if (cur.isEmpty()) w else "$cur $w"
                if (fm.stringWidth(t) <= max || cur.isEmpty()) cur = t else { out += cur; cur = w }
            }
            if (cur.isNotEmpty()) out += cur
            return out.map { l -> if (fm.stringWidth(l) <= max) l else { var x = l; while (x.length > 1 && fm.stringWidth("$x…") > max) x = x.dropLast(1); "$x…" } }
        }
    }

    /** Deja esta ventana detrás de los programas abiertos, pero delante del escritorio de Windows. */
    private fun sendToBack() {
        if (!Win.isWindows || !isDisplayable) return
        try {
            val u = User32.INSTANCE
            val me = WinDef.HWND(Native.getComponentPointer(this))
            val bottom = WinDef.HWND(Pointer.createConstant(1))
            val flags = WinUser.SWP_NOMOVE or WinUser.SWP_NOSIZE or WinUser.SWP_NOACTIVATE
            u.SetWindowPos(me, bottom, 0, 0, 0, 0, flags)
            // El escritorio de Windows (Progman y WorkerW) va más abajo todavía.
            u.EnumWindows({ hwnd, _ ->
                val buf = CharArray(64)
                u.GetClassName(hwnd, buf, buf.size)
                val cls = Native.toString(buf)
                if (cls == "Progman" || cls == "WorkerW") u.SetWindowPos(hwnd, bottom, 0, 0, 0, 0, flags)
                true
            }, null)
        } catch (e: Throwable) {
            Log.w("escritorio al fondo: ${e.message}")
        }
    }

    companion object {
        /** El fondo de pantalla actual de Windows, si hay uno. */
        private fun wallpaperImage(): Image? {
            if (!Win.isWindows) return null
            return try {
                val out = Win.run("reg", "query", "HKCU\\Control Panel\\Desktop", "/v", "WallPaper", timeoutSec = 10).out
                val path = Regex("WallPaper\\s+REG_SZ\\s+(.+)").find(out)?.groupValues?.get(1)?.trim()
                path?.let { File(it) }?.takeIf { it.isFile }?.let { ImageIO.read(it) }
            } catch (_: Exception) {
                null
            }
        }
    }
}

/** Ventana "Todos los programas" (la lista completa del menú Inicio, sin archivos). */
object AllPrograms {
    private var frame: JFrame? = null
    fun open() = SwingUtilities.invokeLater {
        val f = frame ?: JFrame("Todos los programas").also { fr ->
            fr.iconImage = Tray.icon
            fr.defaultCloseOperation = JFrame.HIDE_ON_CLOSE
            fr.contentPane = HomePanel().apply { background = Theme.BG; isOpaque = true }
            fr.setSize(1180, 780)
            fr.setLocationRelativeTo(null)
            frame = fr
        }
        f.isVisible = true
        f.toFront()
    }
}
