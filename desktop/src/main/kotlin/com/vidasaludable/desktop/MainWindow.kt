package com.vidasaludable.desktop

import com.vidasaludable.app.Shared
import java.awt.BorderLayout
import java.awt.CardLayout
import java.awt.Color
import java.awt.Component
import java.awt.Cursor
import java.awt.Dimension
import java.awt.FlowLayout
import java.awt.Graphics
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.swing.BorderFactory
import javax.swing.BoxLayout
import javax.swing.JComponent
import javax.swing.JFrame
import javax.swing.JLabel
import javax.swing.JOptionPane
import javax.swing.JPanel
import javax.swing.JScrollPane
import javax.swing.JTable
import javax.swing.JTextArea
import javax.swing.JTextField
import javax.swing.SwingUtilities
import javax.swing.Timer
import javax.swing.WindowConstants
import javax.swing.table.DefaultTableCellRenderer
import javax.swing.table.DefaultTableModel

/** Ventana principal con menú lateral: Inicio, Protección, Uso del tiempo, Agenda, Lo que sí quiero ver y Cuenta. */
class MainWindow(private val localDns: Boolean) : JFrame("Vida Saludable") {

    private val cards = CardLayout()
    private val content = JPanel(cards).apply { background = Theme.BG }
    private val navItems = mutableListOf<NavItem>()

    private val statusLabel = JLabel()
    private val researchLabel = Theme.label("", 15f, Theme.TEXT, bold = true)
    private val usageModel = object : DefaultTableModel(arrayOf("Programa", "Hoy", "Límite diario"), 0) {
        override fun isCellEditable(row: Int, column: Int) = false
    }
    private val usageTable = JTable(usageModel)
    private val agendaText = JTextArea(12, 50).apply {
        isEditable = false; lineWrap = true; wrapStyleWord = true; font = Theme.font(14f); foreground = Theme.TEXT
        border = BorderFactory.createEmptyBorder(8, 8, 8, 8)
    }
    private val accountLabel = Theme.label("", 15f, Theme.TEXT, bold = true)
    private val backupLabel = Theme.label("", 13f, Theme.MUTED)
    /** El escritorio Vida Saludable (lo crea Main). */
    var desktop: DesktopWindow? = null

    init {
        iconImage = Tray.icon
        defaultCloseOperation = WindowConstants.HIDE_ON_CLOSE // cerrar la ventana no apaga la protección
        minimumSize = Dimension(1060, 720)
        contentPane.background = Theme.BG

        val side = JPanel().apply {
            background = Theme.GREEN_DARK
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
            border = BorderFactory.createEmptyBorder(22, 12, 22, 12)
            preferredSize = Dimension(230, 0)
        }
        side.add(JLabel("Vida Saludable", Ico(Ico.Kind.LEAF, 24, Theme.MINT), JLabel.LEFT).apply { iconTextGap = 10
            font = Theme.font(20f, bold = true); foreground = Color.WHITE; alignmentX = 0f
            border = BorderFactory.createEmptyBorder(0, 10, 24, 0)
        })
        fun section(key: String, icon: Ico.Kind, title: String, panel: JComponent) {
            content.add(panel, key)
            val item = NavItem(icon, title) { select(key) }
            item.key = key
            navItems += item
            side.add(item)
            side.add(Theme.gap(4))
        }
        section("inicio", Ico.Kind.MONITOR, "Escritorio", deskTab())
        section("proteccion", Ico.Kind.SHIELD, "Protección", protectionTab())
        section("uso", Ico.Kind.TIMER, "Uso del tiempo", usageTab())
        section("agenda", Ico.Kind.CALENDAR, "Agenda", agendaTab())
        section("cuenta", Ico.Kind.GEAR, "Configuración", accountTab())
        side.add(javax.swing.Box.createVerticalGlue())
        side.add(JLabel("Protección siempre encendida").apply {
            font = Theme.font(12f); foreground = Color(0x9F, 0xD9, 0xBE); alignmentX = 0f
            border = BorderFactory.createEmptyBorder(0, 10, 0, 0)
        })

        contentPane.layout = BorderLayout()
        contentPane.add(side, BorderLayout.WEST)
        contentPane.add(content, BorderLayout.CENTER)
        select("inicio")
        // Si abre youtube.com en el navegador, se viene a YouTube sano.
        Watcher.onYoutubeHome = { CreceWindow.open() }
        pack()
        setSize(1180, 780)
        setLocationRelativeTo(null)
        Timer(5000) { if (isVisible) refresh() }.start()
        refresh()
    }

    fun showWindow(maximized: Boolean = false) {
        isVisible = true
        extendedState = if (maximized) MAXIMIZED_BOTH else NORMAL
        toFront()
        refresh()
    }


    private fun select(key: String) {
        cards.show(content, key)
        navItems.forEach { it.selected = it.key == key; it.repaint() }
    }

    /** Opción del menú lateral. */
    private class NavItem(icon: Ico.Kind, title: String, onClick: () -> Unit) : JPanel(BorderLayout()) {
        var key = ""
        var selected = false
        private var hover = false
        init {
            isOpaque = false
            alignmentX = 0f
            maximumSize = Dimension(Int.MAX_VALUE, 44)
            preferredSize = Dimension(200, 44)
            border = BorderFactory.createEmptyBorder(0, 12, 0, 8)
            cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
            add(JLabel(title, Ico(icon, 19, Color.WHITE), JLabel.LEFT).apply { iconTextGap = 12; font = Theme.font(15f, bold = true); foreground = Color.WHITE }, BorderLayout.CENTER)
            addMouseListener(object : MouseAdapter() {
                override fun mouseEntered(e: MouseEvent) { hover = true; repaint() }
                override fun mouseExited(e: MouseEvent) { hover = false; repaint() }
                override fun mouseClicked(e: MouseEvent) = onClick()
            })
        }
        override fun paintComponent(g: Graphics) {
            val g2 = g.create() as java.awt.Graphics2D
            g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON)
            if (selected || hover) {
                g2.color = if (selected) Theme.GREEN else Color(0x22, 0x5E, 0x4B)
                g2.fillRoundRect(0, 0, width, height, 14, 14)
            }
            if (selected) { g2.color = Theme.MINT; g2.fillRoundRect(0, 8, 5, height - 16, 4, 4) }
            g2.dispose()
            super.paintComponent(g)
        }
    }

    private fun refresh() {
        researchLabel.text = if (Config.researchMode)
            "Modo investigación activo hasta la medianoche" +
                (if (Config.researchTrigger.isNotBlank()) " (por ${Config.researchTrigger})" else "")
        else "Modo investigación: apagado"
        researchLabel.foreground = if (Config.researchMode) Theme.AMBER.darker() else Theme.MUTED
        val usage = Config.usageToday()
        val limits = Config.limits
        val selected = usageTable.selectedRow.takeIf { it >= 0 }?.let { usageModel.getValueAt(it, 0) }
        usageModel.rowCount = 0
        val names = (usage.entries.sortedByDescending { it.value }.map { it.key } + limits.keys).distinct()
        for (n in names) {
            usageModel.addRow(arrayOf(n.removeSuffix(".exe"), format(usage[n] ?: 0L), limits[n]?.let { "$it min" } ?: "sin límite"))
        }
        if (selected != null) (0 until usageModel.rowCount).firstOrNull { usageModel.getValueAt(it, 0) == selected }
            ?.let { usageTable.setRowSelectionInterval(it, it) }
        val z = ZoneId.systemDefault()
        val fmt = DateTimeFormatter.ofPattern("EEEE d 'de' MMMM, h:mm a", Locale.forLanguageTag("es"))
        agendaText.text = when {
            !Google.calendarReady && Config.icsUrl.isBlank() -> "Todavía no conectaste tu calendario. Toca \"Conectar con Google\" arriba."
            Agenda.lastError != null -> Agenda.lastError
            Agenda.upcoming.isEmpty() -> "No hay eventos con hora en los próximos 7 días (o se está leyendo el calendario)."
            else -> Agenda.upcoming.joinToString("\n") { "•  ${fmt.format(it.begin.atZone(z))}  —  ${it.title}" }
        }
        accountLabel.text = when {
            Google.signedIn -> "Sesión iniciada: ${Config.googleEmail}"
            Config.facebookName.isNotBlank() -> "Sesión con Facebook: ${Config.facebookName} (para guardar tus ajustes en la nube, inicia también con Google)"
            Google.configured -> "Sin iniciar sesión"
            else -> "Falta el ID de cliente de Google (ver abajo)"
        }
        backupLabel.text = if (Config.lastBackup.isNotBlank()) "Último guardado en tu cuenta: ${Config.lastBackup}" else ""
    }

    // ---------- Escritorio ----------

    private fun deskTab(): JComponent {
        val p = page("Escritorio Vida Saludable",
            "Al encender el computador aparece un escritorio propio: tus programas (sin archivos ni carpetas), Crece TV y el " +
                "calendario con la hora a la derecha. La barra de tareas de Windows sigue igual y los programas se abren encima. " +
                "Abre cada ícono con doble clic, como en Windows. Clic derecho en el fondo para más opciones.")
        val c = Theme.Card().apply { layout = BoxLayout(this, BoxLayout.Y_AXIS) }
        c.add(javax.swing.JCheckBox("Mostrar el escritorio Vida Saludable al encender el computador", Config.launcherOnStart).apply {
            isOpaque = false; foreground = Theme.TEXT; font = Theme.font(14f); alignmentX = 0f
            addActionListener {
                Config.launcherOnStart = isSelected
                if (!isSelected) Thread { desktop?.windowsIcons(true) }.start()
            }
        })
        c.add(Theme.gap(10))
        c.add(row(
            Theme.button("Mostrar el escritorio ahora") { desktop?.showDesktop() },
            Theme.button("Abrir Crece TV", Theme.Kind.BLUE) { CreceWindow.open() },
            Theme.button("Todos los programas", Theme.Kind.SOFT) { AllPrograms.open() },
            Theme.button("Actualizar íconos", Theme.Kind.SOFT) { desktop?.reload() },
            Theme.button("Cambiar fondo", Theme.Kind.SOFT) { desktop?.chooseWallpaper() },
        ))
        p.add(c)
        return scroll(p)
    }

    // ---------- Protección ----------

    private fun protectionTab(): JComponent {
        val p = page("Protección del computador",
            "Igual que en el celular: filtro de adultos en todos los navegadores, los sitios prohibidos bloqueados dentro de " +
                "Chrome, Edge, Brave y Firefox, SafeSearch y YouTube restringido, incógnito inhabilitado (la opción sale gris), " +
                "títulos y búsquedas sexuales se cierran, y al agotar un límite el computador queda en modo investigación hasta la medianoche.")
        val state = Theme.Card().apply { layout = BoxLayout(this, BoxLayout.Y_AXIS) }
        state.add(Theme.label("Estado", 17f, Theme.GREEN_DARK, bold = true))
        state.add(Theme.gap(6))
        state.add(statusLabel.apply { font = Theme.font(15f); foreground = Theme.TEXT; alignmentX = 0f })
        state.add(Theme.gap(10))
        state.add(researchLabel)
        state.add(Theme.gap(12))
        state.add(row(
            Theme.button("Reiniciar protección") {
                Config.protectionOn = true
                background("Aplicando la protección…") { Protection.apply(DnsServer.running) }
            },
            Theme.button("Revisar estado", Theme.Kind.SOFT) { checkStatus() },
            Theme.button("Modo investigación ahora", Theme.Kind.WARN) {
                val ok = JOptionPane.showConfirmDialog(this,
                    "Hasta la medianoche solo funcionarán el navegador (sin entretenimiento), estudio y llamadas.\nNo se puede deshacer. ¿Activarlo?",
                    "Modo investigación", JOptionPane.YES_NO_OPTION)
                if (ok == JOptionPane.YES_OPTION) { Config.startResearch("botón"); refresh() }
            },
            Theme.button("Apagar protección (PIN)", Theme.Kind.DANGER) {
                if (Pin.ask(this, "PIN para apagar la protección")) {
                    Config.protectionOn = false
                    background("Quitando las reglas…") { Protection.remove() }
                }
            },
        ))
        p.add(state)
        p.add(Theme.gap(14))

        val words = Theme.Card().apply { layout = BoxLayout(this, BoxLayout.Y_AXIS) }
        words.add(Theme.label("Palabras prohibidas extra", 17f, Theme.GREEN_DARK, bold = true))
        words.add(Theme.text("Además de las que la app ya reconoce (con tildes, números o letras separadas). No se muestran en pantalla " +
            "para no tenerlas a la vista. Agregar es libre; verlas o quitarlas pide PIN."))
        val count = Theme.label("", 13f, Theme.MUTED)
        fun refreshCount() { count.text = "${Config.keywords.size} palabras guardadas (ocultas)" }
        refreshCount()
        words.add(count)
        words.add(Theme.gap(6))
        val field = javax.swing.JPasswordField(30).apply { font = Theme.font(15f); alignmentX = 0f; echoChar = '•'
            maximumSize = Dimension(Int.MAX_VALUE, 38) }
        words.add(Theme.label("Nuevas palabras, separadas por comas (se escriben ocultas):", 13f, Theme.MUTED))
        words.add(field)
        words.add(Theme.gap(8))
        words.add(row(
            Theme.button("Agregar") {
                val add = String(field.password).split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }
                field.text = ""
                if (add.isNotEmpty()) { Config.keywords = (Config.keywords + add).distinct(); refreshCount() }
            },
            Theme.button("Ver o quitar (pide PIN)", Theme.Kind.SOFT) {
                if (!Pin.ask(this, "PIN para ver o quitar palabras")) return@button
                val area = javax.swing.JTextArea(Config.keywords.joinToString(", "), 6, 40).apply { lineWrap = true; wrapStyleWord = true }
                val ok = JOptionPane.showConfirmDialog(this, javax.swing.JScrollPane(area), "Palabras prohibidas",
                    JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE)
                if (ok == JOptionPane.OK_OPTION) {
                    Config.keywords = area.text.split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct()
                    refreshCount()
                }
            },
        ))
        p.add(words)
        p.add(Theme.gap(14))

        val sites = Theme.Card().apply { layout = BoxLayout(this, BoxLayout.Y_AXIS) }
        sites.add(Theme.label("Sitios y enlaces bloqueados extra", 17f, Theme.GREEN_DARK, bold = true, icon = Ico.Kind.LOCK))
        sites.add(Theme.text("Pega enlaces o sitios (por ejemplo https://sitio.com/algo) y se bloquean en todos los navegadores y programas, " +
            "con sus subdominios. Ya vienen bloqueados los sitios para adultos y las redes de anuncios emergentes +18; además los " +
            "navegadores no dejan abrir ventanas emergentes. Agregar es libre; ver o quitar pide PIN."))
        val siteCount = Theme.label("", 13f, Theme.MUTED)
        fun refreshSites() { siteCount.text = "${Config.blockedSites.size} sitios tuyos bloqueados (ocultos)" }
        refreshSites()
        sites.add(siteCount)
        sites.add(Theme.gap(6))
        val siteField = javax.swing.JPasswordField(30).apply { font = Theme.font(15f); alignmentX = 0f; echoChar = '•'
            maximumSize = Dimension(Int.MAX_VALUE, 38) }
        sites.add(Theme.label("Enlaces o sitios, separados por comas o espacios (se escriben ocultos):", 13f, Theme.MUTED))
        sites.add(siteField)
        sites.add(Theme.gap(8))
        fun applySites() = Thread { try { Protection.apply(DnsServer.running) } catch (e: Exception) { Log.w("sitios: ${e.message}") } }
            .apply { isDaemon = true; start() }
        sites.add(row(
            Theme.button("Bloquear", icon = Ico.Kind.LOCK) {
                val add = String(siteField.password).split(',', ' ', '\n', ';').map { com.vidasaludable.app.Blocklist.normalizeSite(it) }
                    .filter { it.isNotEmpty() }
                siteField.text = ""
                if (add.isEmpty()) { JOptionPane.showMessageDialog(this, "No reconocí ningún sitio. Ejemplo: https://sitio.com"); return@button }
                Config.blockedSites = Config.blockedSites + add
                refreshSites(); applySites()
                JOptionPane.showMessageDialog(this, "Listo: ${add.size} sitio(s) bloqueado(s). En los navegadores abiertos se aplica al cerrarlos y abrirlos.")
            },
            Theme.button("Ver o quitar (pide PIN)", Theme.Kind.SOFT) {
                if (!Pin.ask(this, "PIN para ver o quitar sitios")) return@button
                val area = javax.swing.JTextArea(Config.blockedSites.joinToString("\n"), 8, 40)
                val ok = JOptionPane.showConfirmDialog(this, javax.swing.JScrollPane(area), "Sitios bloqueados (uno por línea)",
                    JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE)
                if (ok == JOptionPane.OK_OPTION) {
                    Config.blockedSites = area.text.split('\n', ',', ' ')
                    refreshSites(); applySites()
                }
            },
        ))
        p.add(sites)
        p.add(Theme.gap(14))
        p.add(Theme.text(
            "Si cierras la ventana, la app sigue cuidando junto al reloj. Si alguien la cierra a la fuerza, Windows la vuelve a " +
                "abrir en un minuto y, mientras tanto, el DNS familiar y las reglas de los navegadores siguen puestos. " +
                "Los navegadores aplican las reglas nuevas al cerrarlos y abrirlos otra vez."
        ))
        if (!localDns) p.add(Theme.text("Aviso: no se pudo abrir el filtro propio en 127.0.0.1. Se usa solo el DNS familiar de CleanBrowsing.", Theme.RED))
        SwingUtilities.invokeLater { checkStatus() }
        return scroll(p)
    }

    private fun checkStatus() {
        statusLabel.text = "Revisando…"
        Thread {
            val s = Protection.status()
            fun mark(ok: Boolean) = if (ok) "<b style='color:#2E7D32'>Bien</b> ·" else "<b style='color:#C62828'>Revisar</b> ·"
            val html = "<html><div style='line-height:150%'>" +
                "${mark(Config.protectionOn)} Protección ${if (Config.protectionOn) "encendida" else "APAGADA"}<br>" +
                "${mark(DnsServer.running && s.dns)} Filtro de adultos (DNS)<br>" +
                "${mark(s.browsers)} Navegadores: incógnito inhabilitado, sitios bloqueados, SafeSearch y YouTube restringido<br>" +
                "${mark(s.task)} Se abre sola al iniciar Windows</div></html>"
            SwingUtilities.invokeLater { statusLabel.text = html }
        }.start()
    }

    private fun background(message: String, work: () -> Unit) {
        statusLabel.text = message
        Thread { work(); SwingUtilities.invokeLater { checkStatus() } }.start()
    }

    // ---------- Uso del tiempo ----------

    private fun usageTab(): JComponent {
        val p = JPanel(BorderLayout(0, 14)).apply { isOpaque = false; border = BorderFactory.createEmptyBorder(24, 28, 24, 28) }
        val head = JPanel().apply { isOpaque = false; layout = BoxLayout(this, BoxLayout.Y_AXIS) }
        head.add(Theme.title("Uso del tiempo"))
        head.add(Theme.text(
            "Tiempo de hoy por programa. Pon un límite diario: al agotarse, el computador entra en modo investigación hasta la " +
                "medianoche y los programas que no son de estudio se cierran con la pantalla gris. Subir o quitar un límite pide PIN."
        ))
        p.add(head, BorderLayout.NORTH)
        usageTable.apply {
            rowHeight = 34; font = Theme.font(14f); showHorizontalLines = true; gridColor = Theme.BORDER
            setShowVerticalLines(false)
            tableHeader.font = Theme.font(14f, bold = true); tableHeader.background = Theme.GREEN_LIGHT; tableHeader.foreground = Theme.GREEN_DARK
            tableHeader.preferredSize = Dimension(0, 36)
            val r = object : DefaultTableCellRenderer() {
                override fun getTableCellRendererComponent(t: JTable, v: Any?, sel: Boolean, f: Boolean, row: Int, col: Int): Component {
                    val c = super.getTableCellRendererComponent(t, v, sel, f, row, col)
                    border = BorderFactory.createEmptyBorder(0, 12, 0, 12)
                    if (!sel) background = if (row % 2 == 0) Theme.CARD else Theme.BG
                    foreground = if (col == 2 && v != "sin límite") Theme.GREEN_DARK else Theme.TEXT
                    return c
                }
            }
            columnModel.columns.toList().forEach { it.cellRenderer = r }
        }
        val card = Theme.Card(BorderLayout()).apply {
            add(JScrollPane(usageTable).apply { border = null; viewport.background = Theme.CARD }, BorderLayout.CENTER)
        }
        p.add(card, BorderLayout.CENTER)
        p.add(row(
            Theme.button("Poner límite al seleccionado") { setLimit(selectedExe()) },
            Theme.button("Límite a otro programa…", Theme.Kind.SOFT) {
                val name = JOptionPane.showInputDialog(this, "Nombre del programa (como aparece en el Administrador de tareas), p. ej. discord, steam, whatsapp")
                    ?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return@button
                setLimit(if (name.endsWith(".exe")) name else "$name.exe")
            },
            Theme.button("Quitar límite (PIN)", Theme.Kind.DANGER) {
                val exe = selectedExe() ?: return@button
                if (Config.limits.containsKey(exe) && Pin.ask(this, "PIN para quitar el límite")) {
                    Config.limits = Config.limits - exe; refresh()
                }
            },
        ), BorderLayout.SOUTH)
        return p
    }

    private fun selectedExe(): String? {
        val row = usageTable.selectedRow
        if (row < 0) { JOptionPane.showMessageDialog(this, "Primero elige un programa de la lista."); return null }
        return usageModel.getValueAt(row, 0).toString() + ".exe"
    }

    private fun setLimit(exe: String?) {
        exe ?: return
        val current = Config.limits[exe]
        val min = JOptionPane.showInputDialog(this, "Minutos al día para ${exe.removeSuffix(".exe")}", current ?: 60)
            ?.toString()?.trim()?.toIntOrNull() ?: return
        if (min < 0) return
        if (current != null && min > current && !Pin.ask(this, "Subir el límite pide PIN")) return
        Config.limits = Config.limits + (exe to min)
        refresh()
    }

    // ---------- Agenda ----------

    private fun agendaTab(): JComponent {
        val p = page("Agenda de Google Calendar",
            "Cada evento con hora abre una alarma a pantalla completa con voz. El check se habilita a los " +
                "${Shared.EVENT_WAIT_MS / 60000} minutos y la voz lo recuerda cada ${Shared.REMIND_MS / 60000} minutos.")
        val gcal = Theme.Card().apply { layout = BoxLayout(this, BoxLayout.Y_AXIS) }
        gcal.add(Theme.label("Conectar con tu cuenta de Google", 17f, Theme.GREEN_DARK, bold = true, icon = Ico.Kind.CALENDAR))
        val gcalState = Theme.label("", 13.5f, Theme.MUTED)
        fun refreshGcal() {
            gcalState.text = when {
                Google.calendarReady -> "Conectado: se lee el calendario de ${Config.googleEmail} (solo lectura)."
                Google.signedIn -> "Sesión iniciada, pero falta el permiso del calendario. Toca el botón y marca \"Ver tus calendarios\"."
                else -> "Inicia sesión con Google y acepta el permiso de ver tu calendario. No hay que pegar enlaces."
            }
        }
        refreshGcal()
        gcal.add(gcalState)
        gcal.add(Theme.gap(8))
        gcal.add(row(Theme.button("Conectar con Google", icon = Ico.Kind.USER) {
            googleSignIn()
            // El inicio de sesión corre aparte; se revisa el estado unos segundos después.
            javax.swing.Timer(4000) { refreshGcal(); Agenda.refresh() }.apply { isRepeats = true; start() }
                .let { t -> javax.swing.Timer(300_000) { t.stop() }.apply { isRepeats = false; start() } }
        }))
        p.add(gcal)
        p.add(Theme.gap(14))
        val connect = Theme.Card().apply { layout = BoxLayout(this, BoxLayout.Y_AXIS) }
        connect.add(Theme.label("Otra opción: enlace iCal secreto", 17f, Theme.GREEN_DARK, bold = true))
        connect.add(Theme.text(
            "Abre calendar.google.com en el computador → Configuración (rueda dentada) → elige tu calendario a la izquierda → " +
                "\"Integrar el calendario\" → copia la \"Dirección secreta en formato iCal\" y pégala aquí. Ese enlace es privado: no lo compartas."
        ))
        val url = Theme.field(Config.icsUrl)
        connect.add(url)
        connect.add(Theme.gap(8))
        connect.add(row(
            Theme.button("Guardar enlace") {
                val new = url.text.trim()
                if (Config.icsUrl.isNotBlank() && new != Config.icsUrl && !Pin.ask(this, "Cambiar la agenda pide PIN")) {
                    url.text = Config.icsUrl; return@button
                }
                Config.icsUrl = new
                Agenda.refresh()
                agendaText.text = "Leyendo el calendario…"
            },
            Theme.button("Abrir Google Calendar", Theme.Kind.SOFT) { Win.openUrl("https://calendar.google.com/calendar/r/settings") },
            Theme.button("Probar alarma", Theme.Kind.BLUE) {
                val now = java.time.Instant.now()
                AlarmWindow.open(Ics.Event("prueba", "Prueba de la alarma", "", "Así se verá cada evento de tu agenda.", now, now.plusSeconds(1800)))
            },
        ))
        p.add(connect)
        p.add(Theme.gap(14))
        val list = Theme.Card(BorderLayout()).apply {
            add(Theme.label("Próximos eventos", 17f, Theme.GREEN_DARK, bold = true), BorderLayout.NORTH)
            add(agendaText, BorderLayout.CENTER)
            alignmentX = 0f
        }
        p.add(list)
        return scroll(p)
    }

    // ---------- Cuenta y PIN ----------

    /** Colores de la app: tema (verde por defecto) y modo oscuro. */
    private fun appearanceCard(): JComponent {
        val c = Theme.Card().apply { layout = BoxLayout(this, BoxLayout.Y_AXIS) }
        c.add(Theme.label("Apariencia", 17f, Theme.GREEN_DARK, bold = true, icon = Ico.Kind.STAR))
        c.add(Theme.text("Elige el color de la app y si la quieres en modo oscuro. Se aplica al reabrirla (tarda unos segundos)."))
        var chosen = Config.themeName
        val swatches = JPanel(FlowLayout(FlowLayout.LEFT, 8, 4)).apply { isOpaque = false; alignmentX = 0f }
        val buttons = mutableListOf<javax.swing.JComponent>()
        for (pl in Theme.PALETTES) {
            val b = object : javax.swing.JComponent() {
                init {
                    preferredSize = Dimension(96, 64); toolTipText = pl.name
                    cursor = java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR)
                    addMouseListener(object : java.awt.event.MouseAdapter() {
                        override fun mouseClicked(e: java.awt.event.MouseEvent) { chosen = pl.name; buttons.forEach { it.repaint() } }
                    })
                }
                override fun paintComponent(g: java.awt.Graphics) {
                    val g2 = g.create() as java.awt.Graphics2D
                    g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON)
                    g2.paint = java.awt.GradientPaint(0f, 0f, pl.main, width.toFloat(), 40f, pl.dark)
                    g2.fillRoundRect(2, 2, width - 4, 40, 14, 14)
                    if (chosen == pl.name) {
                        g2.color = Theme.TEXT; g2.stroke = java.awt.BasicStroke(2.5f)
                        g2.drawRoundRect(1, 1, width - 3, 42, 14, 14)
                        Ico(Ico.Kind.CHECK, 20, Color.WHITE).paintIcon(this, g2, width / 2 - 10, 12)
                    }
                    g2.color = Theme.TEXT; g2.font = Theme.font(12.5f, bold = chosen == pl.name)
                    g2.drawString(pl.name, (width - g2.fontMetrics.stringWidth(pl.name)) / 2, 60)
                    g2.dispose()
                }
            }
            buttons += b
            swatches.add(b)
        }
        c.add(swatches)
        val darkBox = javax.swing.JCheckBox("Modo oscuro", Config.darkMode).apply {
            isOpaque = false; foreground = Theme.TEXT; font = Theme.font(14f); alignmentX = 0f
        }
        c.add(darkBox)
        c.add(Theme.gap(8))
        c.add(row(Theme.button("Aplicar y reabrir", icon = Ico.Kind.CHECK) {
            Config.themeName = chosen; Config.darkMode = darkBox.isSelected
            Win.restartApp()
        }))
        return c
    }

    private fun accountTab(): JComponent {
        val p = page("Configuración", "Apariencia, asistente, cuenta y PIN. Inicia sesión con Google para guardar tus ajustes (PIN, límites, palabras, agenda y temas) en tu cuenta y recuperarlos en otro computador.")
        p.add(appearanceCard())
        p.add(Theme.gap(14))
        val g = Theme.Card().apply { layout = BoxLayout(this, BoxLayout.Y_AXIS) }
        g.add(Theme.label("Cuenta de Google", 17f, Theme.GREEN_DARK, bold = true))
        g.add(Theme.gap(6))
        g.add(accountLabel)
        g.add(backupLabel)
        g.add(Theme.gap(10))
        g.add(row(
            Theme.button("Iniciar sesión con Google", Theme.Kind.BLUE) { googleSignIn() },
            Theme.button("Guardar ajustes ahora") { google("Guardando en tu cuenta…") { Google.backup(); "Ajustes guardados en tu cuenta de Google." } },
            Theme.button("Recuperar mis ajustes", Theme.Kind.SOFT) {
                if (!Pin.ask(this, "Recuperar ajustes pide PIN")) return@button
                google("Trayendo tus ajustes…") { if (Google.restore()) "Ajustes recuperados." else "Todavía no hay ajustes guardados en esta cuenta." }
            },
            Theme.button("Cerrar sesión", Theme.Kind.DANGER) {
                if (Pin.ask(this, "Cerrar sesión pide PIN")) { Google.signOut(); refresh() }
            },
        ))
        g.add(Theme.gap(8))
        g.add(Theme.text("Los ajustes se guardan en una carpeta privada de la app en tu Google Drive: no la ves en Drive y otras apps no la pueden leer. " +
            "Con la sesión iniciada se guardan solos cada hora."))
        p.add(g)
        p.add(Theme.gap(14))

        val adv = Theme.Card().apply { layout = BoxLayout(this, BoxLayout.Y_AXIS) }
        adv.add(Theme.label("ID de cliente de Google (una sola vez, lo hace el dueño de la app)", 15f, Theme.GREEN_DARK, bold = true))
        adv.add(Theme.text("Google pide que cada app tenga su propio ID de cliente. Si el instalador ya lo trae, no hace falta tocar esto."))
        val id = Theme.field(Config.googleClientId)
        val secret = Theme.field(Config.googleClientSecret)
        adv.add(Theme.label("ID de cliente", 13f, Theme.MUTED)); adv.add(id); adv.add(Theme.gap(6))
        adv.add(Theme.label("Secreto del cliente", 13f, Theme.MUTED)); adv.add(secret); adv.add(Theme.gap(8))
        val ytKey = Theme.field(Config.youtubeKey)
        adv.add(Theme.label("Clave de la API de YouTube (opcional, si no se usa la sesión de Google)", 13f, Theme.MUTED)); adv.add(ytKey); adv.add(Theme.gap(8))
        adv.add(row(Theme.button("Guardar ID de cliente", Theme.Kind.SOFT) {
            Config.googleClientId = id.text; Config.googleClientSecret = secret.text; Config.youtubeKey = ytKey.text; refresh()
            JOptionPane.showMessageDialog(this, "Listo. Ahora toca \"Iniciar sesión con Google\".")
        }))
        p.add(adv)
        p.add(Theme.gap(14))

        val up = Theme.Card().apply { layout = BoxLayout(this, BoxLayout.Y_AXIS) }
        up.add(Theme.label("Actualizaciones", 17f, Theme.GREEN_DARK, bold = true))
        up.add(Theme.text("Versión instalada: ${Updater.current}. La app busca versiones nuevas cada 6 horas y se instala sola, sin descargar nada a mano. " +
            "El token de GitHub solo hace falta si el repositorio vuelve a ser privado."))
        val token = Theme.field(if (Config.githubToken.isBlank()) "" else "••••••••  (guardado)")
        up.add(Theme.label("Token de GitHub (opcional)", 13f, Theme.MUTED)); up.add(token); up.add(Theme.gap(6))
        up.add(javax.swing.JCheckBox("Actualizar sola", Config.autoUpdate).apply {
            isOpaque = false; foreground = Theme.TEXT; font = Theme.font(13f); alignmentX = 0f
            addActionListener { Config.autoUpdate = isSelected }
        })
        up.add(Theme.gap(6))
        up.add(row(
            Theme.button("Guardar token", Theme.Kind.SOFT) {
                if (!token.text.startsWith("••")) { Config.githubToken = token.text; token.text = "••••••••  (guardado)" }
                JOptionPane.showMessageDialog(this, "Token guardado.")
            },
            Theme.button("Buscar actualizaciones") { Updater.checkFromButton(this) },
        ))
        p.add(up)
        p.add(Theme.gap(14))

        val ai = Theme.Card().apply { layout = BoxLayout(this, BoxLayout.Y_AXIS) }
        ai.add(Theme.label("Asistente de IA (Gemini o Claude)", 17f, Theme.GREEN_DARK, bold = true, icon = Ico.Kind.SPARKLE))
        ai.add(Theme.text("La esfera conversa contigo con Gemini (o Claude) y busca en internet mostrando las fuentes en su panel. " +
            "También puedes conectar la app de escritorio de Claude (claude.ai/download) para pedirle por chat que abra programas, busque en Crece TV, " +
            "lea tu agenda, ponga límites más estrictos o active el modo investigación. Claude nunca puede apagar la protección, " +
            "subir ni quitar límites, activar incógnito ni desinstalar: eso sigue pidiendo tu PIN."))
        ai.add(Theme.gap(6))
        ai.add(javax.swing.JCheckBox("Mostrar la esfera de IA abajo a la derecha (escribir o hablar en vivo)", Config.showOrb).apply {
            isOpaque = false; foreground = Theme.TEXT; font = Theme.font(13f); alignmentX = 0f
            addActionListener { Config.showOrb = isSelected; if (isSelected) AiOrb.show() else AiOrb.hide() }
        })
        fun aiCheck(text: String, v: Boolean, set: (Boolean) -> Unit) = javax.swing.JCheckBox(text, v).apply {
            isOpaque = false; foreground = Theme.TEXT; font = Theme.font(13f); alignmentX = 0f
            addActionListener { set(isSelected) }
        }
        ai.add(aiCheck("Puede ver mi pantalla cuando le escribo o hablo (solo con Gemini)", Config.aiSeeScreen) { Config.aiSeeScreen = it })
        ai.add(aiCheck("Voz natural de Gemini (si falla, usa la voz de Windows)", Config.aiNaturalVoice) { Config.aiNaturalVoice = it })
        ai.add(Theme.gap(6))
        val aiKey = javax.swing.JPasswordField(30).apply { font = Theme.font(14f); alignmentX = 0f; maximumSize = Dimension(Int.MAX_VALUE, 36) }
        val keyLabel = Theme.label("", 13f, Theme.MUTED)
        fun refreshKey() {
            keyLabel.text = "Clave de Gemini (aistudio.google.com/apikey) o de Claude (sk-ant-…)" + when {
                Config.geminiKey.isNotBlank() -> " · usando Gemini"
                Config.anthropicKey.isNotBlank() -> " · usando Claude"
                else -> ""
            }
        }
        refreshKey()
        ai.add(keyLabel)
        ai.add(aiKey)
        ai.add(Theme.gap(6))
        ai.add(row(Theme.button("Guardar y activar", icon = Ico.Kind.CHECK) {
            val k = String(aiKey.password).trim()
            if (k.isNotEmpty()) {
                aiKey.text = ""
                if (k.startsWith("sk-ant-")) {
                    Config.anthropicKey = k; refreshKey(); AiOrb.keyChanged()
                    JOptionPane.showMessageDialog(this, "Clave de Claude guardada cifrada en este computador.")
                } else {
                    keyLabel.text = "Revisando la clave y configurando el asistente…"
                    Thread {
                        val msg = try { Gemini.setup(k) } catch (e: Exception) { "No pude comprobar la clave: ${e.message}" }
                        SwingUtilities.invokeLater { refreshKey(); JOptionPane.showMessageDialog(this, msg) }
                    }.apply { isDaemon = true; start() }
                }
            }
        }, Theme.button("Crear clave de Gemini", Theme.Kind.SOFT, Ico.Kind.GLOBE) { Win.openUrl("https://aistudio.google.com/apikey")
        }, Theme.button("Conectar con Claude") {
            Thread {
                val msg = try { McpServer.connectClaudeDesktop() } catch (e: Exception) { "No se pudo: ${e.message}" }
                SwingUtilities.invokeLater { JOptionPane.showMessageDialog(this, msg) }
            }.start()
        }))
        p.add(ai)
        p.add(Theme.gap(14))

        val pin = Theme.Card().apply { layout = BoxLayout(this, BoxLayout.Y_AXIS) }
        pin.add(Theme.label("PIN", 17f, Theme.GREEN_DARK, bold = true))
        pin.add(Theme.text("El PIN protege apagar la protección, subir o quitar límites, cambiar la agenda y desinstalar. Mejor si lo guarda otra persona de confianza."))
        pin.add(row(Theme.button("Cambiar PIN") {
            if (Pin.ask(this, "PIN actual") && Pin.create(this)) JOptionPane.showMessageDialog(this, "PIN cambiado.")
        }))
        p.add(pin)
        return scroll(p)
    }

    private fun googleSignIn() {
        if (!Google.configured) {
            JOptionPane.showMessageDialog(this, "Primero pega el ID de cliente de Google más abajo (o usa un instalador que ya lo traiga).")
            return
        }
        google("Abriendo Google en tu navegador… elige tu cuenta y vuelve aquí.", needsSession = false) {
            val email = Google.signIn()
            // Si la cuenta ya tenía ajustes, se avisa; si no, se guardan los de este computador.
            try { Google.backup() } catch (_: Exception) {}
            "Sesión iniciada con $email. Tus ajustes quedaron guardados en tu cuenta."
        }
    }

    private fun google(working: String, needsSession: Boolean = true, work: () -> String) {
        if (needsSession && !Google.signedIn) {
            JOptionPane.showMessageDialog(this, "Primero inicia sesión con Google."); return
        }
        accountLabel.text = working
        Thread {
            val msg = try { work() } catch (e: Exception) { "No se pudo: ${e.message}" }
            SwingUtilities.invokeLater { refresh(); JOptionPane.showMessageDialog(this, msg) }
        }.start()
    }

    // ---------- Ayudas ----------

    /** Panel que se ajusta al ancho de la ventana (así los textos largos bajan de línea). */
    private class Column : JPanel(), javax.swing.Scrollable {
        override fun getPreferredScrollableViewportSize(): Dimension = preferredSize
        override fun getScrollableUnitIncrement(r: java.awt.Rectangle, o: Int, d: Int) = 16
        override fun getScrollableBlockIncrement(r: java.awt.Rectangle, o: Int, d: Int) = r.height
        override fun getScrollableTracksViewportWidth() = true
        override fun getScrollableTracksViewportHeight() = false
    }

    private fun page(title: String, intro: String) = Column().apply {
        isOpaque = false
        layout = BoxLayout(this, BoxLayout.Y_AXIS)
        border = BorderFactory.createEmptyBorder(24, 28, 24, 28)
        add(Theme.title(title))
        add(Theme.text(intro))
        add(Theme.gap(6))
    }

    private fun row(vararg buttons: JComponent) = JPanel(FlowLayout(FlowLayout.LEFT, 0, 0)).apply {
        isOpaque = false
        alignmentX = 0f
        buttons.forEachIndexed { i, b -> if (i > 0) add(javax.swing.Box.createHorizontalStrut(10)); add(b) }
        maximumSize = Dimension(Int.MAX_VALUE, preferredSize.height)
    }

    private fun scroll(c: JComponent): JComponent {
        for (child in c.components) {
            if (child !is JComponent) continue
            child.alignmentX = 0f
            if (child is JTextField || child is Theme.Card) child.maximumSize = Dimension(Int.MAX_VALUE, child.maximumSize.height)
        }
        return JScrollPane(c).apply {
            border = null; isOpaque = false; viewport.background = Theme.BG; verticalScrollBar.unitIncrement = 16
        }
    }

    private fun format(sec: Long): String {
        val min = sec / 60
        return if (min < 60) "$min min" else "${min / 60} h ${min % 60} min"
    }
}
