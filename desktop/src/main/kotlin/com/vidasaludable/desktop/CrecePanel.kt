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
    private val longOnly = JCheckBox("Solo videos largos (más de 20 min)").apply { isOpaque = false; foreground = Theme.MUTED; font = Theme.font(13f) }
    private val results = JPanel(GridLayout(0, 4, 14, 14)).apply { isOpaque = false }
    private val status = Theme.label("", 14f, Theme.MUTED)
    private val chips = JPanel().apply { isOpaque = false; alignmentX = 0f; layout = BoxLayout(this, BoxLayout.Y_AXIS) }
    private val images = Executors.newFixedThreadPool(4) { Thread(it).apply { isDaemon = true } }

    init {
        isOpaque = false
        border = BorderFactory.createEmptyBorder(20, 24, 20, 24)

        val head = JPanel().apply { isOpaque = false; layout = BoxLayout(this, BoxLayout.Y_AXIS) }
        val banner = Theme.Banner(BorderLayout(), Theme.PURPLE, Color(0x2A, 0x6F, 0x97)).apply { alignmentX = 0f }
        val bText = JPanel().apply { isOpaque = false; layout = BoxLayout(this, BoxLayout.Y_AXIS) }
        bText.add(Theme.label("🌱  Crece TV", 26f, Color.WHITE, bold = true))
        bText.add(Theme.gap(4))
        bText.add(Theme.label("Videos para aprender y crecer: sin Shorts, sin contenido sexual y con búsqueda segura.", 14f, Color(0xE8, 0xE0, 0xFF)))
        banner.add(bText, BorderLayout.CENTER)
        head.add(banner)
        head.add(Theme.gap(12))

        val bar = JPanel(FlowLayout(FlowLayout.LEFT, 8, 0)).apply { isOpaque = false; alignmentX = 0f }
        bar.add(search)
        bar.add(Theme.button("Buscar") { run(search.text) })
        bar.add(Theme.button("🏠 Para ti", Theme.Kind.SOFT) { search.text = ""; showIntro() })
        bar.add(longOnly)
        search.addActionListener { run(search.text) }
        head.add(bar)
        head.add(Theme.gap(8))
        head.add(chips)
        add(head, BorderLayout.NORTH)

        val wrap = JPanel(BorderLayout()).apply { isOpaque = false; add(status, BorderLayout.NORTH); add(results, BorderLayout.CENTER) }
        add(JScrollPane(object : JPanel(BorderLayout()), javax.swing.Scrollable {
            init { isOpaque = false; add(wrap, BorderLayout.NORTH) }
            override fun getPreferredScrollableViewportSize() = preferredSize
            override fun getScrollableUnitIncrement(r: java.awt.Rectangle, o: Int, d: Int) = 20
            override fun getScrollableBlockIncrement(r: java.awt.Rectangle, o: Int, d: Int) = r.height
            override fun getScrollableTracksViewportWidth() = true
            override fun getScrollableTracksViewportHeight() = false
        }).apply { border = null; isOpaque = false; viewport.isOpaque = false }, BorderLayout.CENTER)

        val opts = JPanel(FlowLayout(FlowLayout.LEFT, 12, 0)).apply { isOpaque = false }
        opts.add(JCheckBox("Si abro youtube.com en el navegador, abrir Crece TV", Config.redirectYoutube).apply {
            isOpaque = false; foreground = Theme.MUTED; font = Theme.font(13f)
            addActionListener { Config.redirectYoutube = isSelected }
        })
        add(opts, BorderLayout.SOUTH)
        fillChips()
        showIntro()
    }

    /** Temas propios (o los educativos) y canales favoritos, como botones rápidos. */
    private fun fillChips() {
        chips.removeAll()
        fun rows(title: String, items: List<javax.swing.JComponent>) {
            items.chunked(4).forEachIndexed { i, part ->
                val r = JPanel(FlowLayout(FlowLayout.LEFT, 8, 4)).apply { isOpaque = false; alignmentX = 0f }
                r.add(Theme.label(if (i == 0) title else "", 13f, Theme.MUTED, bold = true).apply { preferredSize = Dimension(80, 24) })
                part.forEach { r.add(it) }
                r.maximumSize = Dimension(Int.MAX_VALUE, r.preferredSize.height)
                chips.add(r)
            }
        }
        val topics = Config.wantTopics.sorted().ifEmpty { HealthyVideos.TOPICS.take(9) }
        rows("Mis temas:", topics.map { t -> chip(t, Theme.Kind.SOFT) { search.text = t; run(t) } } + chip("＋ tema", Theme.Kind.PRIMARY) {
            val t = JOptionPane.showInputDialog(this, "¿Qué tema quieres ver más? (p. ej. finanzas, inglés, ejercicio)")?.trim()
            if (!t.isNullOrEmpty()) { Config.wantTopics = Config.wantTopics + t; fillChips() }
        })
        val fav = Config.favChannels.ifEmpty { HealthyVideos.CHANNELS.map { it.first }.take(5).toSet() }
        rows("Canales:", fav.sorted().map { c -> chip("★ $c", Theme.Kind.WARN) { search.text = c; run(c) } })
        chips.revalidate(); chips.repaint()
    }

    private fun chip(text: String, kind: Theme.Kind, action: () -> Unit) = Theme.button(text, kind, action).apply {
        font = Theme.font(12.5f, bold = true); margin = java.awt.Insets(5, 12, 5, 12)
    }

    /** Portada "Para ti": al abrir, videos de tus temas mezclados, como la página de inicio pero sana. */
    private fun showIntro() {
        val topics = Config.wantTopics.toList().ifEmpty { HealthyVideos.TOPICS }.shuffled().take(3)
        load("Para ti · ${topics.joinToString(", ")}", "Cargando videos para ti…") {
            val lists = topics.map { t -> try { YouTube.search(t, longOnly.isSelected).take(8) } catch (e: Exception) { if (t == topics.last()) throw e; emptyList() } }
            val mixed = mutableListOf<YouTube.Video>()
            for (i in 0 until 8) lists.forEach { l -> l.getOrNull(i)?.let { mixed += it } }
            mixed.distinctBy { it.id }
        }
    }

    fun searchFor(q: String) { search.text = q; run(q) }

    private fun run(query: String) {
        val q = query.trim()
        if (q.isEmpty()) { showIntro(); return }
        load("Resultados para “$q”", "Buscando “$q”…") { YouTube.search(q, longOnly.isSelected) }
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
                    status.text = if (videos.isEmpty()) "No encontré videos sanos aquí. Prueba otro tema." else title
                    videos.forEach { results.add(VideoCard(it)) }
                }.onFailure { status.text = "No se pudo cargar (¿hay internet?): ${it.message}" }
                results.revalidate(); results.repaint()
            }
        }.apply { isDaemon = true }.start()
    }

    /** El reproductor se abre encima de la ventana de Crece TV. */
    private fun play(v: YouTube.Video) {
        val w = SwingUtilities.getWindowAncestor(this)
        YouTube.play(v, w?.bounds)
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
                    if (img != null) g2.drawImage(img, 0, 0, width, height, null)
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
            buttons.add(chip("▶ Ver", Theme.Kind.PRIMARY) { play(v) })
            buttons.add(chip("★ Canal", Theme.Kind.SOFT) {
                Config.favChannels = Config.favChannels + v.channel; fillChips()
            })
            add(buttons, BorderLayout.SOUTH)
            images.execute {
                try {
                    val img = ImageIO.read(URI(v.thumb).toURL())
                    SwingUtilities.invokeLater { image = img; thumb.repaint() }
                } catch (_: Exception) {}
            }
        }
    }

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    init { horizontalAlignmentFix() }
    private fun horizontalAlignmentFix() { status.horizontalAlignment = SwingConstants.LEFT }
}
