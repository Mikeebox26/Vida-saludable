package com.vidasaludable.desktop

import java.awt.BorderLayout
import java.awt.Dimension
import java.awt.FlowLayout
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.swing.BorderFactory
import javax.swing.Box
import javax.swing.BoxLayout
import javax.swing.JCheckBox
import javax.swing.JPanel
import javax.swing.JScrollPane
import javax.swing.SwingUtilities

/**
 * Sección "Notas" de la ventana principal: un día a la vez, con la agenda de ese día arriba, las notas
 * (con hora opcional y check de hecha) y un botón para que la IA las ordene en un plan del día.
 */
class NotesPanel : JPanel(BorderLayout()) {

    private var day: LocalDate = LocalDate.now()
    private val dayLabel = Theme.label("", 18f, Theme.TEXT, bold = true, icon = Ico.Kind.CALENDAR)
    private val agendaBox = JPanel().apply { isOpaque = false; layout = BoxLayout(this, BoxLayout.Y_AXIS) }
    private val notesBox = JPanel().apply { isOpaque = false; layout = BoxLayout(this, BoxLayout.Y_AXIS) }
    private val timeField = Theme.field("", 5).apply { toolTipText = "Hora opcional, p. ej. 15:30"; maximumSize = Dimension(90, 40) }
    private val textField = Theme.field("", 30).apply { toolTipText = "Escribe la nota y presiona Enter" }
    private val aiText = Theme.text("")
    private val aiButton = Theme.button("Organizar mi día con IA", Theme.Kind.BLUE, Ico.Kind.SPARKLE) { organize() }

    init {
        isOpaque = false
        val col = object : JPanel(), javax.swing.Scrollable {
            override fun getPreferredScrollableViewportSize(): Dimension = preferredSize
            override fun getScrollableUnitIncrement(r: java.awt.Rectangle, o: Int, d: Int) = 16
            override fun getScrollableBlockIncrement(r: java.awt.Rectangle, o: Int, d: Int) = r.height
            override fun getScrollableTracksViewportWidth() = true
            override fun getScrollableTracksViewportHeight() = false
        }.apply {
            isOpaque = false; layout = BoxLayout(this, BoxLayout.Y_AXIS)
            border = BorderFactory.createEmptyBorder(24, 28, 24, 28)
        }
        col.add(Theme.title("Notas"))
        col.add(Theme.text("Notas por día, junto a tu agenda. También puedes pedírselas al asistente: " +
            "\"anota para mañana comprar fruta\", \"¿qué notas tengo hoy?\" o \"léeme mi agenda de la semana\"."))
        col.add(Theme.gap(6))

        val nav = JPanel(FlowLayout(FlowLayout.LEFT, 8, 0)).apply { isOpaque = false; alignmentX = 0f }
        nav.add(Theme.button("Anterior", Theme.Kind.SOFT) { day = day.minusDays(1); reload() })
        nav.add(Theme.button("Hoy", Theme.Kind.SOFT) { day = LocalDate.now(); reload() })
        nav.add(Theme.button("Siguiente", Theme.Kind.SOFT, Ico.Kind.ARROW_RIGHT) { day = day.plusDays(1); reload() })
        nav.add(Box.createHorizontalStrut(10))
        nav.add(dayLabel)
        nav.maximumSize = Dimension(Int.MAX_VALUE, nav.preferredSize.height)
        col.add(nav)
        col.add(Theme.gap(12))

        val agendaCard = Theme.Card().apply { layout = BoxLayout(this, BoxLayout.Y_AXIS); alignmentX = 0f }
        agendaCard.add(Theme.label("Agenda de este día", 16f, Theme.GREEN_DARK, bold = true, icon = Ico.Kind.CLOCK))
        agendaCard.add(Theme.gap(6))
        agendaCard.add(agendaBox)
        col.add(agendaCard)
        col.add(Theme.gap(12))

        val notesCard = Theme.Card().apply { layout = BoxLayout(this, BoxLayout.Y_AXIS); alignmentX = 0f }
        notesCard.add(Theme.label("Mis notas", 16f, Theme.GREEN_DARK, bold = true, icon = Ico.Kind.CHECK))
        notesCard.add(Theme.gap(6))
        notesCard.add(notesBox)
        notesCard.add(Theme.gap(8))
        val add = JPanel(BorderLayout(8, 0)).apply { isOpaque = false; alignmentX = 0f }
        add.add(timeField, BorderLayout.WEST)
        add.add(textField, BorderLayout.CENTER)
        add.add(Theme.button("Agregar", icon = Ico.Kind.PLUS) { addNote() }, BorderLayout.EAST)
        add.maximumSize = Dimension(Int.MAX_VALUE, add.preferredSize.height)
        textField.addActionListener { addNote() }
        notesCard.add(add)
        col.add(notesCard)
        col.add(Theme.gap(12))

        val aiCard = Theme.Card().apply { layout = BoxLayout(this, BoxLayout.Y_AXIS); alignmentX = 0f }
        aiCard.add(Theme.label("Notas inteligentes", 16f, Theme.PURPLE, bold = true, icon = Ico.Kind.SPARKLE))
        aiCard.add(Theme.text("La IA junta tu agenda y tus notas de este día y te propone un plan ordenado por horas."))
        aiCard.add(JPanel(FlowLayout(FlowLayout.LEFT, 0, 0)).apply { isOpaque = false; alignmentX = 0f; add(aiButton) })
        aiCard.add(Theme.gap(6))
        aiCard.add(aiText)
        col.add(aiCard)

        add(JScrollPane(col).apply { border = null; isOpaque = false; viewport.background = Theme.BG; verticalScrollBar.unitIncrement = 16 },
            BorderLayout.CENTER)
        Notes.listeners += { SwingUtilities.invokeLater { reload() } }
        reload()
    }

    private fun addNote() {
        val t = textField.text.trim()
        if (t.isEmpty()) return
        Notes.add(t, day, timeField.text)
        textField.text = ""; timeField.text = ""
        textField.requestFocusInWindow()
    }

    private fun events(): List<Ics.Event> {
        val z = ZoneId.systemDefault()
        val start = day.atStartOfDay(z).toInstant(); val end = day.plusDays(1).atStartOfDay(z).toInstant()
        return (Agenda.calendar + Agenda.upcoming).distinctBy { it.key }.filter { it.begin < end && it.end > start }.sortedBy { it.begin }
    }

    /** Muestra un día (cuando el asistente abre Notas en una fecha). */
    fun showDay(d: LocalDate) { day = d; reload() }

    fun reload() {
        dayLabel.text = Notes.dayName(day).replaceFirstChar { it.uppercase() }
        aiText.text = ""
        val z = ZoneId.systemDefault()
        val hour = DateTimeFormatter.ofPattern("h:mm a", Locale.forLanguageTag("es"))
        agendaBox.removeAll()
        val ev = events()
        if (ev.isEmpty()) agendaBox.add(Theme.label(
            if (Google.calendarReady || Config.icsUrl.isNotBlank()) "Sin eventos en el calendario." else "El calendario se conecta al iniciar sesión con Google.",
            13.5f, Theme.MUTED))
        for (e in ev) {
            val allDay = java.time.Duration.between(e.begin, e.end).toHours() >= 23
            val time = if (allDay) "Todo el día" else "${hour.format(e.begin.atZone(z))} a ${hour.format(e.end.atZone(z))}"
            agendaBox.add(Theme.label("$time   ${e.title}", 14f))
            agendaBox.add(Theme.gap(3))
        }
        notesBox.removeAll()
        val notes = Notes.of(day)
        if (notes.isEmpty()) notesBox.add(Theme.label("Todavía no hay notas para este día.", 13.5f, Theme.MUTED))
        for (n in notes) {
            val row = JPanel(BorderLayout(8, 0)).apply { isOpaque = false; alignmentX = 0f }
            val label = (if (n.time.isNotEmpty()) "${n.time}  " else "") + n.text
            val esc = label.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
            val box = JCheckBox("<html>" + (if (n.done) "<s>$esc</s>" else esc) + "</html>", n.done).apply {
                isOpaque = false; foreground = if (n.done) Theme.MUTED else Theme.TEXT; font = Theme.font(14f)
                addActionListener { Notes.setDone(n.id, isSelected) }
            }
            row.add(box, BorderLayout.CENTER)
            row.add(Theme.button("", Theme.Kind.SOFT, Ico.Kind.TRASH) { Notes.remove(n.id) }.apply {
                toolTipText = "Borrar nota"; margin = java.awt.Insets(4, 8, 4, 8)
            }, BorderLayout.EAST)
            row.maximumSize = Dimension(Int.MAX_VALUE, row.preferredSize.height)
            notesBox.add(row)
            notesBox.add(Theme.gap(4))
        }
        revalidate(); repaint()
    }

    /** Pide a la IA un plan del día con la agenda y las notas (sin herramientas: solo ordena lo que hay). */
    private fun organize() {
        if (!Ai.ready) { aiText.text = "Primero pega tu clave de Gemini en el asistente (la esfera abajo a la derecha)."; return }
        val z = ZoneId.systemDefault()
        val hour = DateTimeFormatter.ofPattern("h:mm a", Locale.forLanguageTag("es"))
        val ev = events().joinToString("\n") { "- ${hour.format(it.begin.atZone(z))} a ${hour.format(it.end.atZone(z))}: ${it.title}" }
        val notes = Notes.of(day).joinToString("\n") { "- " + (if (it.time.isNotEmpty()) "${it.time} " else "") + it.text + if (it.done) " (hecha)" else "" }
        if (ev.isBlank() && notes.isBlank()) { aiText.text = "No hay agenda ni notas en este día para organizar."; return }
        val target = day
        aiButton.isEnabled = false
        aiText.text = "Organizando…"
        Thread {
            val prompt = "Organiza mi día ${Notes.dayName(target)} en un plan corto por horas, en español, sin listas largas ni formato. " +
                "Respeta las horas de la agenda, acomoda las notas pendientes en los huecos, deja pausas y termina con una frase de ánimo. " +
                "No uses herramientas.\nAgenda:\n${ev.ifBlank { "(sin eventos)" }}\nNotas:\n${notes.ifBlank { "(sin notas)" }}"
            val out = try { Ai.newChat().send(prompt).text } catch (e: Exception) {
                if (Ai.usesGemini) Gemini.explain(e) else "No pude hablar con la IA: ${e.message}"
            }
            SwingUtilities.invokeLater {
                aiButton.isEnabled = true
                if (day == target) { aiText.text = out; revalidate() }
            }
        }.apply { isDaemon = true; start() }
    }
}
