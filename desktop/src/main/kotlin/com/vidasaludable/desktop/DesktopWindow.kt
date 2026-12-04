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

    private var wallpaper: Image? = wallpaperImage()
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
        iconImages = Tray.images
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
                    // Los colores del tema elegido en Configuración (el mismo de toda la app).
                    paintTheme(g2, width, height)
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
            add(JMenuItem("Abrir Notas").apply { addActionListener { NotesWindow.open() } })
            add(JMenuItem("Actualizar íconos").apply { addActionListener { reload() } })
            add(JMenuItem("Buscar actualizaciones de Vida Saludable").apply { addActionListener { Updater.checkFromButton(this@DesktopWindow) } })
            addSeparator()
            add(JMenuItem("Cambiar fondo…").apply { addActionListener { chooseWallpaper() } })
            add(JMenuItem("Usar los colores de Vida Saludable").apply { addActionListener {
                Config.deskWallpaper = ""; wallpaper = wallpaperImage(); repaint()
            } })
            add(JMenuItem("Usar el fondo de Windows").apply { addActionListener {
                Config.deskWallpaper = "windows"; wallpaper = wallpaperImage(); repaint()
            } })
        }
        iconsArea.componentPopupMenu = menu
        bg.componentPopupMenu = menu
        iconsArea.addMouseListener(object : MouseAdapter() {
            override fun mousePressed(e: MouseEvent) { select(null) }
        })
        addWindowListener(object : WindowAdapter() {
            override fun windowActivated(e: WindowEvent) { Timer(250) { sendToBack() }.apply { isRepeats = false; start() } }
        })
        // Win+D ("mostrar escritorio") minimiza todo: este escritorio vuelve al momento, porque ES el escritorio.
        addWindowStateListener { e ->
            if (e.newState and ICONIFIED != 0 && shown) Timer(120) { extendedState = NORMAL; sendToBack() }.apply { isRepeats = false; start() }
        }
        Timer(250) { guard() }.start()
        startDesktopHook()
        // Programas nuevos (o desinstalados): el escritorio se actualiza solo.
        Thread({
            var last = runCatching { Apps.signature() }.getOrDefault(0L)
            while (true) {
                Thread.sleep(45_000)
                val now = runCatching { Apps.signature() }.getOrDefault(last)
                if (now != last) { last = now; reload() }
            }
        }, "programas-nuevos").apply { isDaemon = true; start() }
        Timer(1000) { tick() }.start()
        tick()
        reload()
    }

    private var shown = false

    fun showDesktop() {
        bounds = GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
        shown = true
        isVisible = true
        sendToBack()
        // Reemplaza al escritorio de Windows: sus íconos y archivos se ocultan (sin reiniciar el Explorador).
        Thread { windowsIcons(false) }.start()
        // Y el fondo de Windows pasa a ser el mismo de Vida Saludable: aunque Windows muestre su escritorio un
        // instante (al encender, Win+D, "Mostrar escritorio"), se ve igual que el de Vida Saludable.
        Thread { matchWindowsWallpaper() }.start()
    }

    /** Pone de fondo de Windows la misma imagen de este escritorio (colores del tema o la imagen elegida). */
    private fun matchWindowsWallpaper() {
        if (!Win.isWindows) return
        val choice = Config.deskWallpaper
        if (choice == "windows") return
        try {
            val file = if (choice.isNotBlank() && File(choice).isFile) File(choice) else {
                val r = GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice.displayMode
                val w = r.width.coerceAtLeast(800); val h = r.height.coerceAtLeast(600)
                val img = java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_RGB)
                val g = img.createGraphics()
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
                paintTheme(g, w, h)
                g.dispose()
                File(Config.dir, "fondo-vida-saludable-${Config.themeName}.png").also { if (!it.exists()) ImageIO.write(img, "png", it) }
            }
            setWindowsWallpaper(file.absolutePath)
        } catch (e: Throwable) { Log.w("fondo igual al de Windows: ${e.message}") }
    }

    fun chooseWallpaper() {
        val ch = javax.swing.JFileChooser().apply {
            dialogTitle = "Elige una imagen de fondo"
            fileFilter = javax.swing.filechooser.FileNameExtensionFilter("Imágenes", "jpg", "jpeg", "png", "bmp", "gif")
        }
        if (ch.showOpenDialog(this) != javax.swing.JFileChooser.APPROVE_OPTION) return
        val img = try { ImageIO.read(ch.selectedFile) } catch (_: Exception) { null }
        if (img == null) { javax.swing.JOptionPane.showMessageDialog(this, "No pude abrir esa imagen."); return }
        Config.deskWallpaper = ch.selectedFile.absolutePath
        wallpaper = img
        repaint()
        // El fondo de Windows queda igual, para que al pulsar Win+D no se vea otra imagen ni negro ni un instante.
        Thread { setWindowsWallpaper(ch.selectedFile.absolutePath) }.start()
    }

    private interface User32W : com.sun.jna.win32.StdCallLibrary {
        fun SystemParametersInfoW(action: Int, param: Int, value: com.sun.jna.WString, winIni: Int): Boolean
    }

    private fun setWindowsWallpaper(path: String) {
        if (!Win.isWindows) return
        try {
            val u = Native.load("user32", User32W::class.java)
            u.SystemParametersInfoW(0x0014 /* SPI_SETDESKWALLPAPER */, 0, com.sun.jna.WString(path), 0x01 or 0x02)
        } catch (e: Throwable) { Log.w("fondo de Windows: ${e.message}") }
    }

    /** Referencia fuerte al gancho (si no, Java lo borra y deja de avisar). */
    private var hookProc: WinUser.WinEventProc? = null

    /**
     * Gancho de Windows: avisa al instante cuando el escritorio de Windows pasa al frente (Win+D) o cuando
     * minimizan esta ventana, así el escritorio Vida Saludable aparece sin esperar ni mostrar el de Windows.
     */
    private fun startDesktopHook() {
        if (!Win.isWindows) return
        Thread({
            try {
                val u = User32.INSTANCE
                val proc = WinUser.WinEventProc { _, event, hwnd, _, _, _, _ ->
                    if (!shown || hwnd == null) return@WinEventProc
                    val buf = CharArray(64)
                    u.GetClassName(hwnd, buf, buf.size)
                    val cls = Native.toString(buf)
                    val mine = isDisplayable && hwnd.pointer == Native.getComponentPointer(this)
                    if ((event.toInt() == 0x0003 && (cls == "Progman" || cls == "WorkerW")) || (event.toInt() == 0x0016 && mine)) {
                        raiseOverWindowsDesktop()
                    }
                }
                hookProc = proc
                // EVENT_SYSTEM_FOREGROUND (3) y EVENT_SYSTEM_MINIMIZESTART (0x16), sin entrar en otros procesos.
                u.SetWinEventHook(0x0003, 0x0003, null, proc, 0, 0, 0)
                u.SetWinEventHook(0x0016, 0x0016, null, proc, 0, 0, 0)
                val msg = WinUser.MSG()
                while (u.GetMessage(msg, null, 0, 0) != 0) {
                    u.TranslateMessage(msg); u.DispatchMessage(msg)
                }
            } catch (e: Throwable) {
                Log.w("gancho del escritorio: ${e.message}")
            }
        }, "gancho-escritorio").apply { isDaemon = true; start() }
    }

    /** Pone el escritorio Vida Saludable encima del de Windows, sin robar el foco. */
    private fun raiseOverWindowsDesktop() {
        try {
            val u = User32.INSTANCE
            val me = WinDef.HWND(Native.getComponentPointer(this))
            u.ShowWindow(me, WinUser.SW_SHOWNOACTIVATE)
            u.SetWindowPos(me, WinDef.HWND(Pointer.createConstant(0)), 0, 0, 0, 0,
                WinUser.SWP_NOMOVE or WinUser.SWP_NOSIZE or WinUser.SWP_NOACTIVATE or WinUser.SWP_SHOWWINDOW)
            SwingUtilities.invokeLater { if ((extendedState and ICONIFIED) != 0) extendedState = NORMAL }
        } catch (e: Throwable) {
            Log.w("escritorio al frente: ${e.message}")
        }
    }

    /**
     * Vigila que el escritorio Vida Saludable siga siendo el escritorio: si Windows lo minimizó o si el escritorio de
     * Windows pasó al frente (Win+D, clic en "Mostrar escritorio"), lo vuelve a poner justo encima de él.
     */
    private fun guard() {
        if (!shown || !Win.isWindows || !isDisplayable) return
        try {
            val u = User32.INSTANCE
            val me = WinDef.HWND(Native.getComponentPointer(this))
            if ((extendedState and ICONIFIED) != 0 || !u.IsWindowVisible(me)) {
                extendedState = NORMAL
                u.ShowWindow(me, WinUser.SW_SHOWNOACTIVATE)
                sendToBack()
                return
            }
            val fg = u.GetForegroundWindow() ?: return
            val buf = CharArray(64)
            u.GetClassName(fg, buf, buf.size)
            val cls = Native.toString(buf)
            if (cls == "Progman" || cls == "WorkerW") {
                // El escritorio de Windows tiene el foco: nuestro escritorio va delante de él (no hay nada más a la vista).
                u.SetWindowPos(me, WinDef.HWND(Pointer.createConstant(0)), 0, 0, 0, 0,
                    WinUser.SWP_NOMOVE or WinUser.SWP_NOSIZE or WinUser.SWP_NOACTIVATE or WinUser.SWP_SHOWWINDOW)
            }
        } catch (e: Throwable) {
            Log.w("escritorio guardia: ${e.message}")
        }
    }

    /**
     * Muestra u oculta los íconos del escritorio de Windows al momento (lo mismo que "Ver > Mostrar íconos del escritorio").
     */
    fun windowsIcons(show: Boolean) {
        if (!Win.isWindows) return
        try {
            val u = User32.INSTANCE
            var defView: WinDef.HWND? = null
            u.FindWindow("Progman", null)?.let { defView = u.FindWindowEx(it, null, "SHELLDLL_DefView", null) }
            if (defView == null) u.EnumWindows({ hwnd, _ ->
                val dv = u.FindWindowEx(hwnd, null, "SHELLDLL_DefView", null)
                if (dv != null) { defView = dv; false } else true
            }, null)
            val dv = defView ?: return
            val list = u.FindWindowEx(dv, null, "SysListView32", null) ?: return
            if (u.IsWindowVisible(list) != show) u.PostMessage(dv, 0x0111 /* WM_COMMAND */, WinDef.WPARAM(0x7402), WinDef.LPARAM(0))
            // Y queda guardado para el próximo inicio de sesión.
            Win.run("reg", "add", "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Explorer\\Advanced", "/v", "HideIcons",
                "/t", "REG_DWORD", "/d", if (show) "0" else "1", "/f", timeoutSec = 10)
            Config.hideDesktop = !show
        } catch (e: Throwable) {
            Log.w("íconos de Windows: ${e.message}")
        }
    }

    private fun tick() {
        val now = LocalTime.now()
        clock.text = now.format(DateTimeFormatter.ofPattern("h:mm a", Locale.forLanguageTag("es")))
        greeting.text = (when (now.hour) { in 5..11 -> "Buenos días"; in 12..18 -> "Buenas tardes"; else -> "Buenas noches" }) + " · " +
            java.time.LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", Locale.forLanguageTag("es")))
        val r = Config.researchMode && Config.protectionOn
        research.icon = Ico(Ico.Kind.LOCK, 16, Color(0x3A, 0x26, 0x00)); research.text = "Modo investigación hasta la medianoche: solo navegador (sin entretenimiento), estudio y llamadas"
        if (researchBox.isVisible != r) { researchBox.isVisible = r; iconsArea.repaint() }
    }

    fun reload() {
        Thread {
            val shortcuts = try { Apps.loadDesktop() } catch (e: Exception) { Log.w("escritorio: ${e.message}"); emptyList() }
            val list = mutableListOf(
                Item("Vida Saludable", { null }, AppIcons.image(AppIcons.App.VIDA, 96), Theme.GREEN, { false }) { openSettings() },
                Item("Crece TV", { null }, AppIcons.image(AppIcons.App.CRECE_TV, 96), Theme.PURPLE, { Config.researchMode && Config.protectionOn }) {
                    CreceWindow.open()
                },
                Item("Notas", { null }, AppIcons.image(AppIcons.App.NOTAS, 96), Theme.AMBER, { false }) { NotesWindow.open() },
                Item("Asistente IA", { null }, AppIcons.image(AppIcons.App.ASISTENTE, 96), Theme.PURPLE, { false }) { AiOrb.openFromDesktop() },
            )
            // Las demás apps internas de Vida Saludable, cada una con su ícono (abren su sección).
            fun inner(app: AppIcons.App, key: String) =
                Item(app.label, { null }, AppIcons.image(app, 96), app.bottom, { false }) { UiHooks.openSection?.invoke(key) ?: openSettings() }
            list += inner(AppIcons.App.AGENDA, "agenda")
            list += inner(AppIcons.App.USO, "uso")
            list += inner(AppIcons.App.PROTECCION, "proteccion")
            val seen = mutableSetOf("vida saludable", "crece tv", "notas", "asistente ia", "agenda", "uso del tiempo", "protección")
            fun color(n: String) = Theme.TILE_COLORS[Math.floorMod(n.hashCode(), Theme.TILE_COLORS.size)]
            for (s in shortcuts) {
                if (s.isYoutube || !seen.add(s.name.lowercase())) continue // YouTube se reemplaza por Crece TV
                list += Item(s.name, { s.icon }, null, color(s.name), { Apps.blocked(s) }) { Apps.open(s) }
            }
            // Todos los demás programas instalados (menú Inicio), cada uno con su ícono real.
            val all = try { Apps.list.ifEmpty { Apps.load() } } catch (e: Exception) { Log.w("programas: ${e.message}"); emptyList() }
            for (a in all) {
                val low = a.name.lowercase()
                if (low.contains("youtube") || low.startsWith("vida saludable") || !seen.add(low)) continue
                list += Item(a.name, { a.icon }, null, color(a.name), { Apps.blocked(a) }) { Apps.open(a) }
            }
            list += Item("Todos los programas", { null }, null, Theme.BLUE, { false }) { AllPrograms.open() }
            list.forEach { runCatching { it.icon() } } // carga los íconos aquí y no al dibujar
            SwingUtilities.invokeLater { items = list; layoutIcons() }
        }.start()
    }

    /** Íconos en columnas de arriba hacia abajo, como el escritorio de Windows. */
    /** Tamaño del ícono actual: se achica si hay muchos programas, para que quepan todos. */
    private var iconSize = 52

    private fun layoutIcons() {
        iconsArea.removeAll()
        // (ancho, alto, ícono): del más grande al más pequeño; se usa el primero en el que caben todos.
        val sizes = listOf(Triple(96, 112, 52), Triple(86, 100, 44), Triple(78, 90, 38), Triple(70, 80, 32), Triple(64, 72, 28))
        var pick = sizes.last()
        for (sz in sizes) {
            val rows = maxOf(1, (iconsArea.height - 8) / sz.second)
            val cols = maxOf(1, iconsArea.width / sz.first)
            if (rows * cols >= items.size) { pick = sz; break }
        }
        val (cellW, cellH, icon) = pick
        iconSize = icon
        val rows = maxOf(1, (iconsArea.height - 8) / cellH)
        val cols = maxOf(1, iconsArea.width / cellW)
        // Si aun así no caben, se muestran los que quepan y "Todos los programas" queda siempre al final.
        val shown = if (items.size <= rows * cols) items else items.take(rows * cols - 1) + items.last()
        shown.forEachIndexed { i, item ->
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
            val s = iconSize
            val x = (width - s) / 2; val y = 6
            if (locked) g2.composite = AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.45f)
            val icon = item.icon()
            when {
                item.image != null -> {
                    g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
                    g2.drawImage(item.image, x, y, s, s, null)
                }
                icon != null && icon.iconWidth > 0 -> {
                    // El ícono real del programa, escalado al tamaño del escritorio.
                    val img = java.awt.image.BufferedImage(icon.iconWidth, icon.iconHeight, java.awt.image.BufferedImage.TYPE_INT_ARGB)
                    val ig = img.createGraphics(); icon.paintIcon(this, ig, 0, 0); ig.dispose()
                    g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
                    val k = minOf(s.toDouble() / icon.iconWidth, s.toDouble() / icon.iconHeight)
                    val w = (icon.iconWidth * k).toInt(); val h = (icon.iconHeight * k).toInt()
                    g2.drawImage(img, x + (s - w) / 2, y + (s - h) / 2, w, h, null)
                }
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
            if (locked) Ico(Ico.Kind.LOCK, 18, Color.WHITE).paintIcon(this, g2, x + s - 14, y + s - 16)
            // Nombre en blanco con sombra, hasta dos líneas.
            g2.font = Theme.font(if (s >= 44) 12.5f else 11.5f)
            val fm = g2.fontMetrics
            val lines = wrap(item.name, fm, width - 6).take(2)
            lines.forEachIndexed { i, line ->
                val tx = (width - fm.stringWidth(line)) / 2
                val ty = y + s + fm.ascent + 4 + i * (fm.height - 2)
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
        /** Fondo con los colores del tema (el mismo para este escritorio y para el fondo de Windows). */
        fun paintTheme(g2: Graphics2D, width: Int, height: Int) {
            g2.paint = GradientPaint(0f, 0f, Theme.DEEP, width.toFloat(), height.toFloat(), Theme.DEEPEST)
            g2.fillRect(0, 0, width, height)
            g2.color = Color(255, 255, 255, 10)
            g2.fillOval(width - 700, -300, 1000, 1000)
            g2.fillOval(-200, height - 300, 600, 600)
        }

        /** Por defecto, los colores del tema (null). También: una imagen elegida o el fondo de Windows. */
        private fun wallpaperImage(): Image? {
            val choice = Config.deskWallpaper
            if (choice.isBlank()) return null
            if (choice != "windows") {
                try { ImageIO.read(File(choice))?.let { return it } } catch (_: Exception) {}
                return null
            }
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
            fr.iconImages = Tray.images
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
