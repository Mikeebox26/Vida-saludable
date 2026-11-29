package com.vidasaludable.desktop

import java.awt.BorderLayout
import java.awt.Color
import java.awt.Cursor
import java.awt.Dimension
import java.awt.FlowLayout
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.GridLayout
import java.awt.RenderingHints
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.swing.BorderFactory
import javax.swing.BoxLayout
import javax.swing.JCheckBox
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.JScrollPane
import javax.swing.SwingConstants
import javax.swing.SwingUtilities
import javax.swing.Timer
import javax.swing.event.DocumentEvent
import javax.swing.event.DocumentListener

/**
 * Pantalla de inicio del computador (como la del celular): saludo, hora, próximo evento y solo los
 * programas instalados, sin archivos. En modo investigación los programas bloqueados salen grises con candado.
 */
class HomePanel : JPanel(BorderLayout(0, 16)) {

    private val greeting = Theme.label("", 28f, Color.WHITE, bold = true)
    private val clock = Theme.label("", 46f, Color.WHITE, bold = true)
    private val date = Theme.label("", 16f, Color(0xD7, 0xF0, 0xE3))
    private val next = Theme.label("", 15f, Color.WHITE)
    private val research = Theme.label("", 14f, Color(0x3A, 0x26, 0x00), bold = true)
    private val researchBox = Theme.Card(BorderLayout(), Theme.AMBER).apply { add(research); border = BorderFactory.createEmptyBorder(10, 16, 10, 16) }
    private val grid = JPanel(GridLayout(0, 5, 12, 12)).apply { isOpaque = false }
    private val browsersRow = JPanel(FlowLayout(FlowLayout.LEFT, 12, 0)).apply { isOpaque = false }
    private val search = Theme.field("", 24)
    private val status = Theme.label("Leyendo tus programas…", 14f, Theme.MUTED)

    init {
        isOpaque = false
        border = BorderFactory.createEmptyBorder(20, 24, 20, 24)

        val banner = Theme.Banner(BorderLayout(20, 0))
        val left = JPanel().apply { isOpaque = false; layout = BoxLayout(this, BoxLayout.Y_AXIS) }
        left.add(greeting); left.add(Theme.gap(4)); left.add(date); left.add(Theme.gap(10)); left.add(next)
        banner.add(left, BorderLayout.CENTER)
        banner.add(clock, BorderLayout.EAST)

        val top = JPanel().apply { isOpaque = false; layout = BoxLayout(this, BoxLayout.Y_AXIS) }
        banner.alignmentX = 0f; researchBox.alignmentX = 0f
        top.add(banner)
        top.add(Theme.gap(12))
        top.add(researchBox)
        val bar = JPanel(FlowLayout(FlowLayout.LEFT, 8, 0)).apply { isOpaque = false; alignmentX = 0f }
        bar.add(Theme.label("Tus programas", 20f, Theme.TEXT, bold = true))
        bar.add(javax.swing.Box.createHorizontalStrut(16))
        bar.add(Theme.label("Buscar:", 14f, Theme.MUTED))
        bar.add(search)
        bar.add(Theme.button("Recargar programas", Theme.Kind.SOFT) { reload() })
        bar.add(Theme.button("Buscar actualizaciones", Theme.Kind.BLUE, Ico.Kind.ARROW_RIGHT) { Updater.checkFromButton(this) })
        top.add(Theme.gap(8))
        top.add(bar)
        add(top, BorderLayout.NORTH)

        val gridWrap = JPanel().apply { isOpaque = false; layout = BoxLayout(this, BoxLayout.Y_AXIS) }
        browsersRow.alignmentX = 0f; grid.alignmentX = 0f; status.alignmentX = 0f
        gridWrap.add(Theme.label("Navegadores", 15f, Theme.GREEN_DARK, bold = true, icon = Ico.Kind.GLOBE))
        gridWrap.add(Theme.gap(6))
        gridWrap.add(browsersRow)
        gridWrap.add(Theme.gap(14))
        gridWrap.add(Theme.label("Programas", 15f, Theme.GREEN_DARK, bold = true))
        gridWrap.add(Theme.gap(6))
        gridWrap.add(grid)
        gridWrap.add(status)
        val scroller = JScrollPane(object : JPanel(BorderLayout()), javax.swing.Scrollable {
            init { isOpaque = false; add(gridWrap, BorderLayout.NORTH) }
            override fun getPreferredScrollableViewportSize() = preferredSize
            override fun getScrollableUnitIncrement(r: java.awt.Rectangle, o: Int, d: Int) = 20
            override fun getScrollableBlockIncrement(r: java.awt.Rectangle, o: Int, d: Int) = r.height
            override fun getScrollableTracksViewportWidth() = true
            override fun getScrollableTracksViewportHeight() = false
        }).apply { border = null; isOpaque = false; viewport.isOpaque = false; verticalScrollBar.unitIncrement = 20 }
        val center = JPanel(BorderLayout(16, 0)).apply { isOpaque = false }
        center.add(scroller, BorderLayout.CENTER)
        center.add(CalendarWidget(), BorderLayout.EAST)
        add(center, BorderLayout.CENTER)

        val options = JPanel(FlowLayout(FlowLayout.LEFT, 12, 0)).apply { isOpaque = false }
        options.add(check("Abrir esta pantalla al encender el computador", Config.launcherOnStart) { Config.launcherOnStart = it })
        options.add(check("Ocultar los archivos del escritorio de Windows", Config.hideDesktop) { v ->
            Config.hideDesktop = v
            Thread { Apps.hideDesktopFiles(v) }.start()
        })
        add(options, BorderLayout.SOUTH)

        search.document.addDocumentListener(object : DocumentListener {
            override fun insertUpdate(e: DocumentEvent) = fill()
            override fun removeUpdate(e: DocumentEvent) = fill()
            override fun changedUpdate(e: DocumentEvent) = fill()
        })
        Timer(1000) { tick() }.start()
        tick()
        reload()
    }

    private fun check(text: String, value: Boolean, onChange: (Boolean) -> Unit) = JCheckBox(text, value).apply {
        isOpaque = false; foreground = Theme.MUTED; font = Theme.font(13f)
        addActionListener { onChange(isSelected) }
    }

    private var lastResearch: Boolean? = null

    private fun tick() {
        val now = LocalTime.now()
        greeting.text = when (now.hour) { in 5..11 -> "Buenos días"; in 12..18 -> "Buenas tardes"; else -> "Buenas noches" }
        clock.text = now.format(DateTimeFormatter.ofPattern("h:mm a", Locale.forLanguageTag("es")))
        date.text = java.time.LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", Locale.forLanguageTag("es")))
            .replaceFirstChar { it.uppercase() }
        val e = Agenda.upcoming.firstOrNull()
        next.text = if (e == null) "Sin eventos próximos en tu agenda" else
            "Próximo: ${e.title}  ·  " + DateTimeFormatter.ofPattern("EEE h:mm a", Locale.forLanguageTag("es")).format(e.begin.atZone(ZoneId.systemDefault()))
        val r = Config.researchMode && Config.protectionOn
        researchBox.isVisible = r
        research.text = "Modo investigación hasta la medianoche: solo navegador (sin entretenimiento), estudio y llamadas."
        if (lastResearch != null && lastResearch != r) fill()
        lastResearch = r
    }

    fun reload() {
        status.text = "Leyendo tus programas…"
        Thread {
            val list = try { Apps.load() } catch (e: Exception) { Log.w("programas: ${e.message}"); emptyList() }
            SwingUtilities.invokeLater {
                status.text = if (list.isEmpty()) "No se encontraron programas." else ""
                fill()
            }
        }.start()
    }

    private fun fill() {
        val q = search.text.trim().lowercase()
        val (browsers, others) = Apps.list.partition { it.exe != null && it.exe in Watcher.BROWSERS }
        browsersRow.removeAll()
        for (app in browsers) browsersRow.add(Tile(app))
        if (browsers.isEmpty()) browsersRow.add(Theme.label("No se encontraron navegadores.", 13f, Theme.MUTED))
        grid.removeAll()
        for (app in others.filter { q.isEmpty() || it.name.lowercase().contains(q) }) grid.add(Tile(app))
        grid.revalidate(); grid.repaint(); browsersRow.revalidate(); browsersRow.repaint()
    }

    /** Cuadro de un programa: ícono y nombre. */
    private class Tile(val app: Apps.App) : JPanel(BorderLayout(0, 6)) {
        private var hover = false
        private val locked = Apps.blocked(app)
        private val color = Theme.TILE_COLORS[Math.floorMod(app.name.hashCode(), Theme.TILE_COLORS.size)]

        init {
            isOpaque = false
            preferredSize = Dimension(130, 118)
            border = BorderFactory.createEmptyBorder(12, 8, 10, 8)
            cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
            toolTipText = app.name
            val icon = object : JLabel("", SwingConstants.CENTER) {
                override fun paintComponent(g: Graphics) {
                    val g2 = g.create() as Graphics2D
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
                    val s = 52
                    val x = (width - s) / 2; val y = (height - s) / 2
                    g2.color = if (locked) Color(0xB8, 0xBF, 0xBC) else color
                    g2.fillRoundRect(x, y, s, s, 16, 16)
                    val img = app.icon
                    if (img != null && !locked) {
                        g2.color = Color.WHITE
                        g2.fillRoundRect(x + 3, y + 3, s - 6, s - 6, 13, 13)
                        img.paintIcon(this, g2, x + (s - img.iconWidth) / 2, y + (s - img.iconHeight) / 2)
                    } else {
                        g2.color = Color.WHITE
                        g2.font = Theme.font(if (locked) 22f else 24f, bold = true)
                        if (locked) Ico(Ico.Kind.LOCK, 26, Color.WHITE).paintIcon(this, g2, x + (s - 26) / 2, y + (s - 26) / 2)
                        else {
                            val t = app.name.trim().take(1).uppercase()
                            val fm = g2.fontMetrics
                            g2.drawString(t, x + (s - fm.stringWidth(t)) / 2, y + (s + fm.ascent - fm.descent) / 2)
                        }
                    }
                    g2.dispose()
                }
            }.apply { preferredSize = Dimension(60, 60) }
            val name = JLabel("<html><div style='text-align:center;width:100px'>" +
                app.name.replace("&", "&amp;").replace("<", "&lt;") + "</div></html>", SwingConstants.CENTER).apply {
                font = Theme.font(12.5f); foreground = if (locked) Theme.MUTED else Theme.TEXT
            }
            add(icon, BorderLayout.CENTER)
            add(name, BorderLayout.SOUTH)
            addMouseListener(object : MouseAdapter() {
                override fun mouseEntered(e: MouseEvent) { hover = true; repaint() }
                override fun mouseExited(e: MouseEvent) { hover = false; repaint() }
                override fun mouseClicked(e: MouseEvent) {
                    if (Apps.blocked(app)) Overlay.show("Modo investigación hasta la medianoche", "${app.name} está bloqueado por hoy.")
                    else Apps.open(app)
                }
            })
        }

        override fun paintComponent(g: Graphics) {
            val g2 = g.create() as Graphics2D
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g2.color = if (hover) Theme.GREEN_LIGHT else Theme.CARD
            g2.fillRoundRect(0, 0, width - 1, height - 1, 18, 18)
            g2.color = Theme.BORDER
            g2.drawRoundRect(0, 0, width - 1, height - 1, 18, 18)
            g2.dispose()
            super.paintComponent(g)
        }
    }
}
