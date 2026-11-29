package com.vidasaludable.desktop

import com.vidasaludable.app.HealthyVideos
import com.vidasaludable.app.Shared
import java.awt.BorderLayout
import java.awt.Desktop
import java.awt.Dimension
import java.awt.FlowLayout
import java.awt.Font
import java.awt.GridLayout
import java.net.URI
import java.net.URLEncoder
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.swing.BorderFactory
import javax.swing.BoxLayout
import javax.swing.JButton
import javax.swing.JComponent
import javax.swing.JFrame
import javax.swing.JLabel
import javax.swing.JOptionPane
import javax.swing.JPanel
import javax.swing.JScrollPane
import javax.swing.JTabbedPane
import javax.swing.JTable
import javax.swing.JTextArea
import javax.swing.JTextField
import javax.swing.SwingUtilities
import javax.swing.Timer
import javax.swing.WindowConstants
import javax.swing.table.DefaultTableModel

/** Ventana principal: Protección, Uso del tiempo, Agenda, Lo que sí quiero ver y PIN. */
class MainWindow(private val localDns: Boolean) : JFrame("Vida Saludable") {

    private val statusLabel = JLabel()
    private val researchLabel = JLabel()
    private val usageModel = object : DefaultTableModel(arrayOf("Programa", "Hoy", "Límite diario"), 0) {
        override fun isCellEditable(row: Int, column: Int) = false
    }
    private val usageTable = JTable(usageModel)
    private val agendaText = JTextArea(12, 50).apply { isEditable = false; lineWrap = true; wrapStyleWord = true }

    init {
        iconImage = Tray.icon
        defaultCloseOperation = WindowConstants.HIDE_ON_CLOSE // cerrar la ventana no apaga la protección
        minimumSize = Dimension(760, 560)
        val tabs = JTabbedPane()
        tabs.addTab("Protección", protectionTab())
        tabs.addTab("Uso del tiempo", usageTab())
        tabs.addTab("Agenda", agendaTab())
        tabs.addTab("Lo que sí quiero ver", healthyTab())
        tabs.addTab("PIN", pinTab())
        contentPane = tabs
        pack()
        setLocationRelativeTo(null)
        Timer(5000) { if (isVisible) refresh() }.start()
        refresh()
    }

    fun showWindow() {
        isVisible = true
        extendedState = NORMAL
        toFront()
        refresh()
    }

    private fun refresh() {
        researchLabel.text = if (Config.researchMode)
            "<html><b>Modo investigación activo hasta la medianoche</b>" +
                (if (Config.researchTrigger.isNotBlank()) " (por ${esc(Config.researchTrigger)})" else "") + "</html>"
        else "Modo investigación: apagado"
        val usage = Config.usageToday().entries.sortedByDescending { it.value }
        val limits = Config.limits
        usageModel.rowCount = 0
        val names = (usage.map { it.key } + limits.keys).distinct()
        for (n in names) {
            val sec = Config.usageToday()[n] ?: 0L
            usageModel.addRow(arrayOf(n.removeSuffix(".exe"), format(sec), limits[n]?.let { "$it min" } ?: "sin límite"))
        }
        val z = ZoneId.systemDefault()
        val fmt = DateTimeFormatter.ofPattern("EEEE d 'de' MMMM, h:mm a", Locale.forLanguageTag("es"))
        agendaText.text = when {
            Config.icsUrl.isBlank() -> "Todavía no conectaste tu calendario. Mira los pasos arriba."
            Agenda.lastError != null -> Agenda.lastError
            Agenda.upcoming.isEmpty() -> "No hay eventos con hora en los próximos 7 días (o se está leyendo el calendario)."
            else -> Agenda.upcoming.joinToString("\n") { "• ${fmt.format(it.begin.atZone(z))}  —  ${it.title}" }
        }
    }

    // ---------- Protección ----------

    private fun protectionTab(): JComponent {
        val p = column()
        p.add(title("Protección del computador"))
        p.add(text(
            "Igual que en el celular: filtro de adultos en todos los navegadores, SafeSearch y YouTube restringido, " +
                "incógnito imposible, títulos y búsquedas sexuales se cierran, y al agotar un límite el computador queda " +
                "en modo investigación hasta la medianoche."
        ))
        p.add(statusLabel)
        p.add(researchLabel)
        val buttons = JPanel(FlowLayout(FlowLayout.LEFT))
        buttons.add(JButton("Reiniciar protección").apply {
            addActionListener {
                Config.protectionOn = true
                background("Aplicando la protección…") { Protection.apply(DnsServer.running) }
            }
        })
        buttons.add(JButton("Revisar estado").apply { addActionListener { checkStatus() } })
        buttons.add(JButton("Modo investigación ahora").apply {
            addActionListener {
                val ok = JOptionPane.showConfirmDialog(this@MainWindow,
                    "Hasta la medianoche solo funcionarán el navegador (sin entretenimiento), estudio y llamadas.\nNo se puede deshacer. ¿Activarlo?",
                    "Modo investigación", JOptionPane.YES_NO_OPTION)
                if (ok == JOptionPane.YES_OPTION) { Config.startResearch("botón"); refresh() }
            }
        })
        buttons.add(JButton("Apagar protección (PIN)").apply {
            addActionListener {
                if (Pin.ask(this@MainWindow, "PIN para apagar la protección")) {
                    Config.protectionOn = false
                    background("Quitando las reglas…") { Protection.remove() }
                }
            }
        })
        p.add(buttons)
        p.add(title("Palabras prohibidas extra"))
        val words = JTextField(Config.keywords.joinToString(", "), 40)
        p.add(words)
        p.add(JButton("Guardar palabras").apply {
            addActionListener {
                val new = words.text.split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }
                // Quitar palabras pide PIN; agregar no.
                if (!new.containsAll(Config.keywords) && !Pin.ask(this@MainWindow, "PIN para quitar palabras")) return@addActionListener
                Config.keywords = new
                JOptionPane.showMessageDialog(this@MainWindow, "Listo.")
            }
        })
        p.add(text(
            "Si cierras la ventana, la app sigue cuidando junto al reloj. Si alguien la cierra a la fuerza, Windows la vuelve a " +
                "abrir en un minuto y, mientras tanto, el DNS familiar y las reglas de los navegadores siguen puestos."
        ))
        if (!localDns) p.add(text("Aviso: no se pudo abrir el filtro propio en 127.0.0.1. Se usa solo el DNS familiar de CleanBrowsing."))
        SwingUtilities.invokeLater { checkStatus() }
        return scroll(p)
    }

    private fun checkStatus() {
        statusLabel.text = "Revisando…"
        Thread {
            val s = Protection.status()
            fun mark(ok: Boolean) = if (ok) "✅" else "⚠️"
            val html = "<html>" +
                "${mark(Config.protectionOn)} Protección ${if (Config.protectionOn) "encendida" else "APAGADA"}<br>" +
                "${mark(DnsServer.running && s.dns)} Filtro de adultos (DNS)<br>" +
                "${mark(s.browsers)} Navegadores sin incógnito, con SafeSearch y YouTube restringido<br>" +
                "${mark(s.task)} Se abre sola al iniciar Windows<br></html>"
            SwingUtilities.invokeLater { statusLabel.text = html }
        }.start()
    }

    private fun background(message: String, work: () -> Unit) {
        statusLabel.text = message
        Thread { work(); SwingUtilities.invokeLater { checkStatus() } }.start()
    }

    // ---------- Uso del tiempo ----------

    private fun usageTab(): JComponent {
        val p = JPanel(BorderLayout(8, 8))
        p.border = BorderFactory.createEmptyBorder(12, 12, 12, 12)
        p.add(text(
            "Tiempo de hoy por programa. Pon un límite diario: al agotarse, el computador entra en modo investigación hasta la " +
                "medianoche y los programas que no son de estudio se cierran con la pantalla gris. Subir o quitar un límite pide PIN."
        ), BorderLayout.NORTH)
        p.add(JScrollPane(usageTable), BorderLayout.CENTER)
        val buttons = JPanel(FlowLayout(FlowLayout.LEFT))
        buttons.add(JButton("Poner límite al seleccionado").apply { addActionListener { setLimit(selectedExe()) } })
        buttons.add(JButton("Límite a otro programa…").apply {
            addActionListener {
                val name = JOptionPane.showInputDialog(this@MainWindow, "Nombre del programa (como aparece en el Administrador de tareas), p. ej. discord, steam, whatsapp")
                    ?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return@addActionListener
                setLimit(if (name.endsWith(".exe")) name else "$name.exe")
            }
        })
        buttons.add(JButton("Quitar límite (PIN)").apply {
            addActionListener {
                val exe = selectedExe() ?: return@addActionListener
                if (Config.limits.containsKey(exe) && Pin.ask(this@MainWindow, "PIN para quitar el límite")) {
                    Config.limits = Config.limits - exe; refresh()
                }
            }
        })
        p.add(buttons, BorderLayout.SOUTH)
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
        val p = column()
        p.add(title("Agenda de Google Calendar"))
        p.add(text(
            "Cada evento con hora abre una alarma a pantalla completa con voz. El check se habilita a los " +
                "${Shared.EVENT_WAIT_MS / 60000} minutos y la voz lo recuerda cada ${Shared.REMIND_MS / 60000} minutos.\n\n" +
                "Para conectarlo (una sola vez): abre calendar.google.com en el computador → ⚙ Configuración → elige tu " +
                "calendario a la izquierda → \"Integrar el calendario\" → copia la \"Dirección secreta en formato iCal\" y pégala aquí. " +
                "Ese enlace es privado: no lo compartas."
        ))
        val url = JTextField(Config.icsUrl, 50)
        p.add(url)
        val buttons = JPanel(FlowLayout(FlowLayout.LEFT))
        buttons.add(JButton("Guardar enlace").apply {
            addActionListener {
                val new = url.text.trim()
                if (Config.icsUrl.isNotBlank() && new != Config.icsUrl && !Pin.ask(this@MainWindow, "Cambiar la agenda pide PIN")) {
                    url.text = Config.icsUrl; return@addActionListener
                }
                Config.icsUrl = new
                Agenda.refresh()
                agendaText.text = "Leyendo el calendario…"
            }
        })
        buttons.add(JButton("Probar alarma").apply {
            addActionListener {
                val now = java.time.Instant.now()
                AlarmWindow.open(Ics.Event("prueba", "Prueba de la alarma", "", "Así se verá cada evento de tu agenda.", now, now.plusSeconds(1800)))
            }
        })
        p.add(buttons)
        p.add(title("Próximos eventos"))
        p.add(JScrollPane(agendaText))
        return scroll(p)
    }

    // ---------- Lo que sí quiero ver ----------

    private fun healthyTab(): JComponent {
        val p = column()
        p.add(title("Lo que sí quiero ver"))
        p.add(text("Los mismos temas y canales educativos del celular. Se abren como búsqueda en YouTube (modo restringido)."))
        val grid = JPanel(GridLayout(0, 2, 8, 8))
        for (topic in HealthyVideos.TOPICS) grid.add(JButton(topic).apply { addActionListener { youtube(topic) } })
        p.add(grid)
        p.add(title("Canales"))
        val ch = JPanel(GridLayout(0, 1, 4, 4))
        for ((name, what) in HealthyVideos.CHANNELS) ch.add(JButton("$name — $what").apply { addActionListener { youtube(name) } })
        p.add(ch)
        return scroll(p)
    }

    private fun youtube(q: String) {
        try {
            Desktop.getDesktop().browse(URI("https://www.youtube.com/results?search_query=" + URLEncoder.encode(q, "UTF-8")))
        } catch (_: Exception) {}
    }

    // ---------- PIN ----------

    private fun pinTab(): JComponent {
        val p = column()
        p.add(title("PIN"))
        p.add(text("El PIN protege apagar la protección, subir o quitar límites, cambiar la agenda y desinstalar. Mejor si lo guarda otra persona de confianza."))
        p.add(JButton("Cambiar PIN").apply {
            addActionListener {
                if (Pin.ask(this@MainWindow, "PIN actual") && Pin.create(this@MainWindow)) JOptionPane.showMessageDialog(this@MainWindow, "PIN cambiado.")
            }
        })
        return scroll(p)
    }

    // ---------- Ayudas ----------

    private fun column() = JPanel().apply {
        layout = BoxLayout(this, BoxLayout.Y_AXIS)
        border = BorderFactory.createEmptyBorder(12, 16, 12, 16)
    }

    private fun scroll(c: JComponent): JComponent {
        // En columna: todo alineado a la izquierda y los campos de texto sin estirarse hacia abajo.
        for (child in c.components) {
            if (child !is JComponent) continue
            child.alignmentX = 0f
            if (child is JTextField) child.maximumSize = Dimension(Int.MAX_VALUE, child.preferredSize.height)
            if (child is JPanel && child.layout is FlowLayout) child.maximumSize = Dimension(Int.MAX_VALUE, child.preferredSize.height)
        }
        return JScrollPane(c).apply { border = null; verticalScrollBar.unitIncrement = 16 }
    }

    private fun title(t: String) = JLabel(t).apply {
        font = font.deriveFont(Font.BOLD, 18f)
        border = BorderFactory.createEmptyBorder(12, 0, 6, 0)
        alignmentX = 0f
    }

    private fun text(t: String) = JTextArea(t).apply {
        isEditable = false; lineWrap = true; wrapStyleWord = true; isOpaque = false
        border = BorderFactory.createEmptyBorder(4, 0, 8, 0)
        alignmentX = 0f
    }

    private fun format(sec: Long): String {
        val min = sec / 60
        return if (min < 60) "$min min" else "${min / 60} h ${min % 60} min"
    }

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;")
}
