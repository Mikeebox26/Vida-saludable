package com.vidasaludable.desktop

import com.vidasaludable.app.HealthyVideos
import java.awt.BorderLayout
import java.awt.Color
import java.awt.Cursor
import java.awt.Dimension
import java.awt.FlowLayout
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.GridLayout
import java.awt.Image
import java.awt.RenderingHints
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.net.URI
import java.util.concurrent.Executors
import javax.imageio.ImageIO
import javax.swing.BorderFactory
import javax.swing.BoxLayout
import javax.swing.JCheckBox
import javax.swing.JLabel
import javax.swing.JOptionPane
import javax.swing.JPanel
import javax.swing.JScrollPane
import javax.swing.SwingConstants
import javax.swing.SwingUtilities

/**
 * Crece TV: programa propio de videos para aprender. Buscador, tus temas y canales favoritos, y videos sin
 * Shorts ni contenido sexual (los videos vienen de YouTube con búsqueda segura estricta).
 */
class CrecePanel : JPanel(BorderLayout(0, 14)) {

    private val search = Theme.field("", 30)
    private val results = JPanel(GridLayout(0, 2, 12, 12)).apply { isOpaque = false }

    /** Lado derecho: fondo de color y, encima, el reproductor (una ventana de Edge metida aquí). */
    private val videoArea = object : JPanel(BorderLayout()) {
        override fun paintComponent(g: Graphics) {
            val g2 = g.create() as Graphics2D
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            if (Player.playing && !Player.floating) { g2.color = Color.BLACK; g2.fillRect(0, 0, width, height); g2.dispose(); return }
            g2.paint = java.awt.GradientPaint(0f, 0f, Theme.GREEN, width.toFloat(), height.toFloat(), Theme.DEEP)
            g2.fillRoundRect(0, 0, width, height, 22, 22)
            g2.color = Color(255, 255, 255, 22)
            g2.fillOval(width - height / 2, -height / 4, height, height)
            g2.fillOval(-height / 5, height - height / 3, height / 2, height / 2)
            Ico(if (Player.floating) Ico.Kind.SCREEN else Ico.Kind.PLAY, 64, Color(255, 255, 255, 230)).paintIcon(this, g2, width / 2 - 32, height / 2 - 70)
            g2.font = Theme.font(17f, bold = true); g2.color = Color.WHITE
            val t = if (Player.floating) "El video está en la ventana emergente" else "Elige un video"
            g2.drawString(t, (width - g2.fontMetrics.stringWidth(t)) / 2, height / 2 + 26)
            g2.font = Theme.font(13.5f); g2.color = Color(255, 255, 255, 200)
            val t2 = if (Player.floating) "Para traerlo aquí, toca el botón de volver en el mini reproductor." else "Se verá aquí; luego puedes ponerlo en pantalla completa o en ventana emergente."
            g2.drawString(t2, (width - g2.fontMetrics.stringWidth(t2)) / 2, height / 2 + 50)
            g2.dispose()
        }
    }.apply { isOpaque = false }
    /** El video y, debajo, la franja de subtítulos. */
    private val stage = object : JPanel(BorderLayout()) {
        override fun paintComponent(g: Graphics) {
            if (Player.playing && !Player.floating) { g.color = Color(0x0B, 0x0F, 0x13); g.fillRect(0, 0, width, height) }
        }
    }.apply { isOpaque = false; add(videoArea, BorderLayout.CENTER); add(SubtitleBar.strip, BorderLayout.SOUTH) }
    private lateinit var head: JPanel
    private lateinit var list: JScrollPane
    private val status = Theme.label("", 14f, Theme.MUTED)
    private val images = Executors.newFixedThreadPool(4) { Thread(it).apply { isDaemon = true } }
    private val tabRecommended = Theme.button("Recomendados", Theme.Kind.PRIMARY, Ico.Kind.STAR) { show(Tab.RECOMMENDED) }
    private val tabRecent = Theme.button("Recientes", Theme.Kind.SOFT, Ico.Kind.CLOCK) { show(Tab.RECENT) }
    private val tabDocs = Theme.button("Documentales", Theme.Kind.SOFT, Ico.Kind.GLOBE) { show(Tab.DOCS) }
    private val tabLive = Theme.button("En vivo", Theme.Kind.SOFT, Ico.Kind.MONITOR) { show(Tab.LIVE) }
    private val tabBooks = Theme.button("Audiolibros", Theme.Kind.SOFT, Ico.Kind.MIC) { show(Tab.BOOKS) }
    private val shown = mutableListOf<YouTube.Video>()

    private enum class Tab { RECOMMENDED, RECENT, DOCS, LIVE, BOOKS, SEARCH }

    init {
        isOpaque = false
        border = BorderFactory.createEmptyBorder(20, 24, 20, 24)

        head = JPanel().apply { isOpaque = false; layout = BoxLayout(this, BoxLayout.Y_AXIS) }
        val banner = Theme.Banner(BorderLayout()).apply { alignmentX = 0f }
        val bText = JPanel().apply { isOpaque = false; layout = BoxLayout(this, BoxLayout.Y_AXIS) }
        bText.add(Theme.label("Crece TV", 26f, Color.WHITE, bold = true, icon = Ico.Kind.LEAF))
        bText.add(Theme.gap(4))
        bText.add(Theme.label("Videos de tus temas para limpiar tu algoritmo: sin Shorts, sin contenido sexual y en modo restringido.", 14f, Color(255, 255, 255, 225)))
        banner.add(bText, BorderLayout.CENTER)
        head.add(banner)
        head.add(Theme.gap(12))

        val bar = JPanel(FlowLayout(FlowLayout.LEFT, 8, 0)).apply { isOpaque = false; alignmentX = 0f }
        bar.add(search)
        bar.add(Theme.button("Buscar", icon = Ico.Kind.SEARCH) { run(search.text) })
        bar.add(Theme.button("Mis temas", Theme.Kind.SOFT, Ico.Kind.GEAR) { editTopics() })
        search.addActionListener { run(search.text) }
        head.add(bar)
        head.add(Theme.gap(10))
        // Pestañas: lo productivo de tus temas (documentales, programas en vivo y audiolibros).
        val tabs = JPanel(FlowLayout(FlowLayout.LEFT, 8, 0)).apply { isOpaque = false; alignmentX = 0f }
        for (b in listOf(tabRecommended, tabRecent, tabDocs, tabLive, tabBooks)) { b.font = Theme.font(13f, bold = true); tabs.add(b) }
        head.add(tabs)
        head.add(Theme.gap(10))
        add(head, BorderLayout.NORTH)

        val wrap = JPanel(BorderLayout(0, 10)).apply { isOpaque = false; add(status, BorderLayout.NORTH); add(results, BorderLayout.CENTER) }
        list = JScrollPane(object : JPanel(BorderLayout()), javax.swing.Scrollable {
            init { isOpaque = false; add(wrap, BorderLayout.NORTH) }
            override fun getPreferredScrollableViewportSize() = preferredSize
            override fun getScrollableUnitIncrement(r: java.awt.Rectangle, o: Int, d: Int) = 20
            override fun getScrollableBlockIncrement(r: java.awt.Rectangle, o: Int, d: Int) = r.height
            override fun getScrollableTracksViewportWidth() = true
            override fun getScrollableTracksViewportHeight() = false
        }).apply {
            border = null; isOpaque = false; viewport.isOpaque = false
            preferredSize = Dimension(530, 400)
            verticalScrollBar.unitIncrement = 20
        }
        // Videos a la izquierda; a la derecha el reproductor sobre un fondo de color.
        // Al ver un video, el video ocupa toda la ventana (sin más videos alrededor).
        val body = JPanel(BorderLayout(16, 0)).apply { isOpaque = false }
        body.add(list, BorderLayout.WEST)
        body.add(stage, BorderLayout.CENTER)
        add(body, BorderLayout.CENTER)

        Player.stage = videoArea
        // El marco nativo donde va la ventana del video (recorta la barra de título de Edge).
        Player.embedHost.isVisible = false
        videoArea.add(Player.embedHost, BorderLayout.CENTER)
        Player.onChange = { SwingUtilities.invokeLater { refreshPlayer() } }
        videoArea.addComponentListener(object : java.awt.event.ComponentAdapter() {
            override fun componentResized(e: java.awt.event.ComponentEvent) = Player.place()
            override fun componentMoved(e: java.awt.event.ComponentEvent) = Player.place()
            override fun componentShown(e: java.awt.event.ComponentEvent) = Player.place()
        })
        refreshPlayer()
        show(Tab.RECOMMENDED)
    }

    /** Los temas configurados para limpiar el algoritmo (o los educativos si aún no hay). */
    private fun topics(): List<String> = Config.wantTopics.toList().filter { it.isNotBlank() }.ifEmpty { HealthyVideos.TOPICS }

    private fun editTopics() {
        val now = topics().joinToString(", ")
        val t = JOptionPane.showInputDialog(this, "Tus temas, separados por comas (p. ej. finanzas, inglés, Blender, ejercicio):", now) ?: return
        val list = t.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        if (list.isNotEmpty()) { Config.wantTopics = list; show(Tab.RECOMMENDED) }
    }

    private fun mark(tab: Tab) {
        fun paint(b: javax.swing.JButton, on: Boolean) {
            val k = if (on) Theme.Kind.PRIMARY else Theme.Kind.SOFT
            b.background = k.bg; b.foreground = k.fg; b.repaint()
        }
        paint(tabRecommended, tab == Tab.RECOMMENDED); paint(tabRecent, tab == Tab.RECENT)
        paint(tabDocs, tab == Tab.DOCS); paint(tabLive, tab == Tab.LIVE); paint(tabBooks, tab == Tab.BOOKS)
    }

    /**
     * Recomendados: lo mejor de cada tema. Recientes: lo más nuevo. Documentales: documentales e investigaciones
     * largas (más de 20 min). En vivo: programas y transmisiones en directo. Audiolibros: libros narrados completos.
     */
    private fun show(tab: Tab) {
        mark(tab)
        val list = topics().shuffled().take(6)
        val (label, query) = when (tab) {
            Tab.RECENT -> "Recientes de tus temas" to { t: String -> YouTube.search(t, recent = true) }
            Tab.DOCS -> "Documentales e investigaciones" to { t: String -> YouTube.search("$t documental completo", long = true) }
            Tab.LIVE -> "En vivo ahora" to { t: String -> YouTube.search(t, live = true) }
            Tab.BOOKS -> "Audiolibros" to { t: String -> YouTube.search("$t audiolibro completo en español", long = true) }
            else -> "Recomendados para ti" to { t: String -> YouTube.search(t) }
        }
        load("$label · ${list.joinToString(", ")}", "Cargando videos…") {
            val lists = list.map { t -> try { query(t).take(6) } catch (e: Exception) { Log.w("Crece TV $t: ${e.message}"); emptyList() } }
            val mixed = mutableListOf<YouTube.Video>()
            for (i in 0 until 6) lists.forEach { l -> l.getOrNull(i)?.let { mixed += it } }
            if (mixed.isEmpty() && tab != Tab.LIVE) throw RuntimeException("no llegaron videos")
            mixed.distinctBy { it.id }
        }
    }

    fun searchFor(q: String) { search.text = q; run(q) }

    private fun run(query: String) {
        val q = query.trim()
        if (q.isEmpty()) { show(Tab.RECOMMENDED); return }
        mark(Tab.SEARCH)
        load("Resultados para “$q”", "Buscando “$q”…") { YouTube.search(q) }
    }

    private var loadId = 0

    private fun load(title: String, waiting: String, fetch: () -> List<YouTube.Video>) {
        val id = ++loadId
        status.text = waiting
        results.removeAll(); results.revalidate(); results.repaint()
        Thread {
            val list = try { Result.success(fetch()) } catch (e: Exception) { Result.failure(e) }
            SwingUtilities.invokeLater {
                if (id != loadId) return@invokeLater
                list.onSuccess { videos ->
                    status.text = if (videos.isEmpty()) "No encontré videos sanos aquí ahora. Prueba otra pestaña o tema." else title
                    shown.clear(); shown += videos
                    videos.forEach { results.add(VideoCard(it)) }
                }.onFailure { status.text = "No se pudieron cargar los videos (¿hay internet?): ${it.message}" }
                results.revalidate(); results.repaint()
            }
        }.apply { isDaemon = true }.start()
    }

    /** El video llena Crece TV; anterior/siguiente recorren la lista que se está viendo. */
    private fun play(v: YouTube.Video) = YouTube.play(v, shown.toList())

    private fun refreshPlayer() {
        val full = Player.playing && !Player.floating && Player.expanded
        head.isVisible = !full
        list.isVisible = !full
        border = if (full) BorderFactory.createEmptyBorder() else BorderFactory.createEmptyBorder(20, 24, 20, 24)
        revalidate(); repaint()
        videoArea.repaint()
        SwingUtilities.invokeLater { Player.place() }
    }

    /** Tarjeta de un video: miniatura, título, canal y botones. */
    private inner class VideoCard(val v: YouTube.Video) : Theme.Card(BorderLayout(0, 8)) {
        private var image: Image? = null
        init {
            border = BorderFactory.createEmptyBorder(10, 10, 10, 10)
            val thumb = object : JLabel() {
                override fun paintComponent(g: Graphics) {
                    val g2 = g.create() as Graphics2D
                    g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
                    g2.clip = java.awt.geom.RoundRectangle2D.Float(0f, 0f, width.toFloat(), height.toFloat(), 14f, 14f)
                    val img = image
                    if (img != null) {
                        // Recorte tipo "cubrir": llena el cuadro sin estirar la imagen.
                        val iw = img.getWidth(null).coerceAtLeast(1); val ih = img.getHeight(null).coerceAtLeast(1)
                        val sc = maxOf(width.toDouble() / iw, height.toDouble() / ih)
                        val dw = (iw * sc).toInt(); val dh = (ih * sc).toInt()
                        g2.drawImage(img, (width - dw) / 2, (height - dh) / 2, dw, dh, null)
                    }
                    else { g2.color = Theme.GREEN_LIGHT; g2.fillRect(0, 0, width, height) }
                    if (v.length.isNotBlank()) {
                        g2.font = Theme.font(11.5f, bold = true)
                        val tw = g2.fontMetrics.stringWidth(v.length)
                        g2.color = Color(0, 0, 0, 190); g2.fillRoundRect(width - tw - 14, height - 24, tw + 10, 18, 6, 6)
                        g2.color = Color.WHITE; g2.drawString(v.length, width - tw - 9, height - 10)
                    }
                    g2.color = Color(0, 0, 0, 120); g2.fillOval(width / 2 - 22, height / 2 - 22, 44, 44)
                    g2.color = Color.WHITE
                    g2.fillPolygon(intArrayOf(width / 2 - 7, width / 2 - 7, width / 2 + 11), intArrayOf(height / 2 - 11, height / 2 + 11, height / 2), 3)
                    g2.dispose()
                }
            }.apply { preferredSize = Dimension(220, 124); cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR) }
            thumb.addMouseListener(object : MouseAdapter() { override fun mouseClicked(e: MouseEvent) = play(v) })
            add(thumb, BorderLayout.NORTH)
            val info = JPanel().apply { isOpaque = false; layout = BoxLayout(this, BoxLayout.Y_AXIS) }
            info.add(JLabel("<html><div style='width:190px'><b>" + esc(v.title) + "</b></div></html>").apply {
                font = Theme.font(13f); foreground = Theme.TEXT; alignmentX = 0f
            })
            info.add(Theme.gap(4))
            info.add(Theme.label(v.channel, 12f, Theme.MUTED))
            if (v.views.isNotBlank()) info.add(Theme.label(v.views, 11.5f, Theme.MUTED))
            add(info, BorderLayout.CENTER)
            val buttons = JPanel(FlowLayout(FlowLayout.LEFT, 6, 0)).apply { isOpaque = false }
            buttons.add(chip("Ver", Theme.Kind.PRIMARY, Ico.Kind.PLAY) { play(v) })
            add(buttons, BorderLayout.SOUTH)
            images.execute {
                try {
                    val img = ImageIO.read(URI(v.thumb).toURL())
                    SwingUtilities.invokeLater { image = img; thumb.repaint() }
                } catch (_: Exception) {}
            }
        }
    }

    private fun chip(text: String, kind: Theme.Kind, icon: Ico.Kind? = null, action: () -> Unit) = Theme.button(text, kind, icon, action).apply {
        font = Theme.font(12.5f, bold = true); margin = java.awt.Insets(5, 12, 5, 12)
    }

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    init { horizontalAlignmentFix() }
    private fun horizontalAlignmentFix() { status.horizontalAlignment = SwingConstants.LEFT }
}
