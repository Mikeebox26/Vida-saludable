package com.vidasaludable.desktop

import java.awt.BorderLayout
import java.awt.Color
import java.awt.Cursor
import java.awt.Dimension
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.GridLayout
import java.awt.RenderingHints
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import javax.swing.BorderFactory
import javax.swing.BoxLayout
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.JWindow
import javax.swing.SwingConstants
import javax.swing.Timer

/**
 * Calendario del mes para la pantalla de inicio. Los días con asuntos tienen un punto; al pasar el cursor
 * (sin hacer clic) aparece una ventanita con los asuntos y su hora. Cada asunto suena con su alarma.
 */
class CalendarWidget : Theme.Card(BorderLayout(0, 10)) {

    private val es = Locale.forLanguageTag("es")
    private var month = YearMonth.now()
    private val title = Theme.label("", 17f, Theme.GREEN_DARK, bold = true).apply { horizontalAlignment = SwingConstants.CENTER }
    private val days = JPanel(GridLayout(0, 7, 4, 4)).apply { isOpaque = false }
    private val list = JPanel().apply { isOpaque = false; layout = BoxLayout(this, BoxLayout.Y_AXIS) }
    private var lastSignature = ""

    init {
        preferredSize = Dimension(330, 0)
        val head = JPanel(BorderLayout()).apply { isOpaque = false }
        head.add(Theme.button("‹", Theme.Kind.SOFT) { month = month.minusMonths(1); build() }, BorderLayout.WEST)
        head.add(title, BorderLayout.CENTER)
        head.add(Theme.button("›", Theme.Kind.SOFT) { month = month.plusMonths(1); build() }, BorderLayout.EAST)
        add(head, BorderLayout.NORTH)
        add(days, BorderLayout.CENTER)
        val bottom = JPanel(BorderLayout(0, 6)).apply { isOpaque = false }
        bottom.add(Theme.label("Asuntos importantes", 15f, Theme.GREEN_DARK, bold = true), BorderLayout.NORTH)
        bottom.add(list, BorderLayout.CENTER)
        add(bottom, BorderLayout.SOUTH)
        build()
        // Se actualiza solo cuando cambia la agenda.
        Timer(5000) {
            val sig = Agenda.calendar.joinToString { it.key } + LocalDate.now()
            if (sig != lastSignature) build()
        }.start()
    }

    private fun eventsOn(day: LocalDate): List<Ics.Event> {
        val z = ZoneId.systemDefault()
        return Agenda.calendar.filter { it.begin.atZone(z).toLocalDate() == day }
    }

    private fun build() {
        lastSignature = Agenda.calendar.joinToString { it.key } + LocalDate.now()
        title.text = month.month.getDisplayName(TextStyle.FULL, es).replaceFirstChar { it.uppercase() } + " " + month.year
        days.removeAll()
        for (d in listOf("L", "M", "M", "J", "V", "S", "D")) days.add(JLabel(d, SwingConstants.CENTER).apply {
            font = Theme.font(12f, bold = true); foreground = Theme.MUTED
        })
        val first = month.atDay(1)
        repeat(first.dayOfWeek.value - 1) { days.add(JLabel()) }
        for (i in 1..month.lengthOfMonth()) days.add(Day(month.atDay(i)))
        days.revalidate(); days.repaint()

        list.removeAll()
        val z = ZoneId.systemDefault()
        val fmt = DateTimeFormatter.ofPattern("EEE d · h:mm a", es)
        val next = Agenda.upcoming.take(5)
        if (next.isEmpty()) list.add(Theme.text(if (!Google.calendarReady && Config.icsUrl.isBlank()) "Tu agenda aparece al iniciar sesión con Google." else "Sin asuntos próximos."))
        for (e in next) {
            list.add(Theme.label(fmt.format(e.begin.atZone(z)), 12f, Theme.GREEN, bold = true, icon = Ico.Kind.CLOCK))
            list.add(Theme.label("   " + e.title.take(38), 13.5f, Theme.TEXT))
            list.add(Theme.gap(6))
        }
        list.revalidate(); list.repaint()
    }

    /** Un día del mes. */
    private inner class Day(val date: LocalDate) : JLabel(date.dayOfMonth.toString(), SwingConstants.CENTER) {
        private val events = eventsOn(date)
        private val today = date == LocalDate.now()
        private var hover = false
        init {
            font = Theme.font(13f, bold = today || events.isNotEmpty())
            foreground = if (today) Color.WHITE else Theme.TEXT
            preferredSize = Dimension(38, 36)
            if (events.isNotEmpty()) cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
            addMouseListener(object : MouseAdapter() {
                override fun mouseEntered(e: MouseEvent) { hover = true; repaint(); if (events.isNotEmpty()) Popup.show(this@Day, date, events) }
                override fun mouseExited(e: MouseEvent) { hover = false; repaint(); Popup.hide() }
            })
        }
        override fun paintComponent(g: Graphics) {
            val g2 = g.create() as Graphics2D
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            val s = minOf(width, height) - 4
            val x = (width - s) / 2; val y = (height - s) / 2
            when {
                today -> { g2.color = Theme.GREEN; g2.fillOval(x, y, s, s) }
                hover -> { g2.color = Theme.GREEN_LIGHT; g2.fillOval(x, y, s, s) }
            }
            if (events.isNotEmpty()) {
                g2.color = if (today) Color.WHITE else Theme.AMBER
                g2.fillOval(width / 2 - 3, height - 8, 6, 6)
            }
            g2.dispose()
            super.paintComponent(g)
        }
    }

    /** Ventanita que sale al pasar el cursor. */
    private object Popup {
        private var window: JWindow? = null
        private val es = Locale.forLanguageTag("es")

        fun show(anchor: JLabel, date: LocalDate, events: List<Ics.Event>) {
            hide()
            val z = ZoneId.systemDefault()
            val hour = DateTimeFormatter.ofPattern("h:mm a", es)
            val panel = Theme.Card().apply {
                layout = BoxLayout(this, BoxLayout.Y_AXIS)
                border = BorderFactory.createEmptyBorder(10, 14, 10, 14)
            }
            panel.add(Theme.label(date.format(DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", es)).replaceFirstChar { it.uppercase() },
                14f, Theme.GREEN_DARK, bold = true))
            panel.add(Theme.gap(6))
            for (e in events.take(8)) {
                panel.add(Theme.label("${hour.format(e.begin.atZone(z))} – ${hour.format(e.end.atZone(z))}", 12.5f, Theme.GREEN, bold = true))
                panel.add(Theme.label("    ${e.title.take(50)}", 13.5f, Theme.TEXT))
                if (e.location.isNotBlank()) panel.add(Theme.label(e.location.take(50), 12f, Theme.MUTED, icon = Ico.Kind.PIN))
                panel.add(Theme.gap(4))
            }
            if (events.size > 8) panel.add(Theme.label("y ${events.size - 8} más…", 12f, Theme.MUTED))
            val w = JWindow(javax.swing.SwingUtilities.getWindowAncestor(anchor))
            w.background = Color(0, 0, 0, 0)
            w.contentPane = panel
            w.pack()
            val p = anchor.locationOnScreen
            // A la izquierda del día, para que no se salga de la pantalla (el calendario está a la derecha).
            w.setLocation(p.x - w.width - 8, p.y - 10)
            w.isAlwaysOnTop = true
            w.isVisible = true
            window = w
        }

        fun hide() { window?.dispose(); window = null }
    }
}
