package com.vidasaludable.desktop

import java.awt.BorderLayout
import java.awt.Color
import java.awt.Cursor
import java.awt.Dimension
import java.awt.FlowLayout
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.GraphicsEnvironment
import java.awt.RadialGradientPaint
import java.awt.RenderingHints
import java.awt.Window
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.geom.Point2D
import javax.swing.BorderFactory
import javax.swing.Box
import javax.swing.BoxLayout
import javax.swing.JFrame
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.JPasswordField
import javax.swing.JScrollPane
import javax.swing.JWindow
import javax.swing.SwingUtilities
import javax.swing.Timer

/**
 * La esfera de IA: flota abajo a la derecha. Un clic abre la conversación, donde se le puede escribir o
 * hablarle "en vivo": escucha, responde en voz alta y vuelve a escuchar hasta que la persona diga "adiós".
 */
object AiOrb {

    private enum class State { IDLE, LISTENING, THINKING, SPEAKING }

    @Volatile private var state = State.IDLE
    @Volatile private var live = false
    private var phase = 0.0
    private var orb: JWindow? = null
    private var panel: JFrame? = null
    private var chat: Ai.Conversation = Ai.newChat()
    private var chatIsGemini = Ai.usesGemini

    private val messages = JPanel().apply { isOpaque = false; layout = BoxLayout(this, BoxLayout.Y_AXIS) }
    private val scroll = JScrollPane(messages).apply { border = null; isOpaque = false; viewport.isOpaque = false
        horizontalScrollBarPolicy = JScrollPane.HORIZONTAL_SCROLLBAR_NEVER }
    private val input = Theme.field("", 20)
    private val statusLabel = Theme.label("", 12.5f, Theme.MUTED)
    private val liveButton = Theme.button("Hablar en vivo", Theme.Kind.BLUE, Ico.Kind.MIC) { toggleLive() }
    private val seeScreen = javax.swing.JCheckBox("Puede ver mi pantalla", Config.aiSeeScreen).apply {
        isOpaque = false; foreground = Theme.TEXT; font = Theme.font(12.5f)
        toolTipText = "Si lo marcas, con cada mensaje le envío una foto de tu pantalla para que te ayude con lo que ves."
        addActionListener { Config.aiSeeScreen = isSelected }
    }

    private const val SIZE = 74

    fun show() = SwingUtilities.invokeLater {
        if (orb != null) { orb!!.isVisible = true; return@invokeLater }
        val w = JWindow()
        w.background = Color(0, 0, 0, 0)
        w.isAlwaysOnTop = true
        w.type = Window.Type.UTILITY
        val view = object : JPanel() {
            init { isOpaque = false; cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR); toolTipText = "Asistente de Vida Saludable" }
            override fun paintComponent(g: Graphics) = paintOrb(g as Graphics2D, width, height)
        }
        view.addMouseListener(object : MouseAdapter() {
            override fun mouseClicked(e: MouseEvent) {
                if (SwingUtilities.isRightMouseButton(e)) { openPanel(); toggleLive() } else togglePanel()
            }
        })
        w.contentPane = view
        w.setSize(SIZE + 16, SIZE + 16)
        place(w)
        w.isVisible = true
        orb = w
        Timer(40) {
            phase += 0.08
            view.repaint()
            if (!w.isAlwaysOnTop) w.isAlwaysOnTop = true
        }.start()
        // Si cambia la resolución o la barra de tareas, se vuelve a colocar.
        Timer(5000) { place(w) }.start()
    }

    /** Desde el ícono del escritorio: muestra la esfera y abre la conversación. */
    fun openFromDesktop() = SwingUtilities.invokeLater { show(); SwingUtilities.invokeLater { openPanel() } }

    /** Imagen de la esfera para el ícono del escritorio. */
    fun iconImage(size: Int): java.awt.image.BufferedImage {
        val img = java.awt.image.BufferedImage(size, size, java.awt.image.BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        val r = size / 2f - 2
        val c = size / 2f
        g.paint = RadialGradientPaint(Point2D.Float(c - r * 0.3f, c - r * 0.4f), r * 1.7f, floatArrayOf(0f, 0.45f, 1f),
            arrayOf(Color(255, 255, 255, 235), Color(0x9F, 0x7B, 0xFF), Color(0x1F, 0x8A, 0x9E)))
        g.fillOval((c - r).toInt(), (c - r).toInt(), (r * 2).toInt(), (r * 2).toInt())
        val s = (size * 0.42).toInt()
        Ico(Ico.Kind.SPARKLE, s, Color(255, 255, 255, 230)).paintIcon(null, g, (c - s / 2f).toInt(), (c - s / 2f).toInt())
        g.dispose()
        return img
    }

    fun hide() = SwingUtilities.invokeLater { orb?.isVisible = false; panel?.isVisible = false; stopLive() }

    private fun place(w: Window) {
        val r = GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
        w.setLocation(r.x + r.width - w.width - 14, r.y + r.height - w.height - 10)
    }

    // ---------- Dibujo de la esfera ----------

    private fun paintOrb(g: Graphics2D, wd: Int, ht: Int) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        val pulse = when (state) {
            State.IDLE -> 0.04 * Math.sin(phase * 0.6)
            State.LISTENING -> 0.10 * Math.sin(phase * 2.2)
            State.THINKING -> 0.05 * Math.sin(phase * 4.0)
            State.SPEAKING -> 0.08 * Math.abs(Math.sin(phase * 3.1)) + 0.04 * Math.sin(phase * 7.3)
        }
        val base = SIZE * (0.86 + pulse)
        val cx = wd / 2f; val cy = ht / 2f
        val (c1, c2) = when (state) {
            State.LISTENING -> Color(0x3D, 0xD6, 0xB0) to Color(0x1B, 0x5E, 0xC9)
            State.THINKING -> Color(0xB3, 0x8B, 0xFF) to Color(0x4B, 0x2A, 0x9E)
            State.SPEAKING -> Color(0x6E, 0xE7, 0xF9) to Color(0x6C, 0x3B, 0xD8)
            State.IDLE -> Color(0x9F, 0x7B, 0xFF) to Color(0x1F, 0x8A, 0x9E)
        }
        // Halo
        val halo = (base * 1.18).toFloat()
        g.paint = RadialGradientPaint(Point2D.Float(cx, cy), halo / 2, floatArrayOf(0.55f, 1f),
            arrayOf(Color(c1.red, c1.green, c1.blue, 90), Color(c1.red, c1.green, c1.blue, 0)))
        g.fillOval((cx - halo / 2).toInt(), (cy - halo / 2).toInt(), halo.toInt(), halo.toInt())
        // Esfera con brillo que gira
        val r = (base / 2).toFloat()
        val hx = cx + (r * 0.35f * Math.cos(phase * 0.7)).toFloat()
        val hy = cy - r * 0.35f + (r * 0.12f * Math.sin(phase * 0.9)).toFloat()
        g.paint = RadialGradientPaint(Point2D.Float(hx, hy), r * 1.6f, floatArrayOf(0f, 0.45f, 1f),
            arrayOf(Color(255, 255, 255, 235), c1, c2))
        g.fillOval((cx - r).toInt(), (cy - r).toInt(), (r * 2).toInt(), (r * 2).toInt())
        if (state == State.LISTENING) {
            Ico(Ico.Kind.MIC, 24, Color(255, 255, 255, 220)).paintIcon(null, g, (cx - 12).toInt(), (cy - 12).toInt())
        }
    }

    // ---------- Panel de conversación ----------

    private fun togglePanel() { if (panel?.isVisible == true) { panel!!.isVisible = false; stopLive() } else openPanel() }

    private fun openPanel() {
        val f = panel ?: buildPanel().also { panel = it }
        val r = GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
        f.setLocation(r.x + r.width - f.width - 14, r.y + r.height - f.height - SIZE - 30)
        f.isVisible = true
        f.toFront()
        input.requestFocusInWindow()
        if (!Ai.ready) showKeyCard()
        refreshChat()
    }

    private fun buildPanel(): JFrame {
        val f = JFrame("Asistente de Vida Saludable")
        f.isUndecorated = true
        f.type = Window.Type.UTILITY
        f.isAlwaysOnTop = true
        f.iconImage = Tray.icon
        val root = Theme.Card(BorderLayout(0, 10)).apply { border = BorderFactory.createEmptyBorder(14, 14, 14, 14) }
        val head = JPanel(BorderLayout()).apply { isOpaque = false }
        head.add(Theme.label("Asistente", 18f, Theme.PURPLE, bold = true, icon = Ico.Kind.SPARKLE), BorderLayout.WEST)
        val hb = JPanel(FlowLayout(FlowLayout.RIGHT, 6, 0)).apply { isOpaque = false }
        hb.add(small("Nueva", Ico.Kind.PLUS) { chat.clear(); messages.removeAll(); messages.revalidate(); messages.repaint() })
        hb.add(small("", Ico.Kind.CLOSE) { f.isVisible = false; stopLive() })
        head.add(hb, BorderLayout.EAST)
        root.add(head, BorderLayout.NORTH)
        root.add(scroll, BorderLayout.CENTER)
        val bottom = JPanel().apply { isOpaque = false; layout = BoxLayout(this, BoxLayout.Y_AXIS) }
        val row = JPanel(BorderLayout(6, 0)).apply { isOpaque = false; alignmentX = 0f }
        row.add(input, BorderLayout.CENTER)
        row.add(Theme.button("", icon = Ico.Kind.SEND) { sendTyped() }.apply { toolTipText = "Enviar" }, BorderLayout.EAST)
        input.addActionListener { sendTyped() }
        bottom.add(row)
        bottom.add(Theme.gap(8))
        val row2 = JPanel(BorderLayout(6, 0)).apply { isOpaque = false; alignmentX = 0f }
        row2.add(liveButton, BorderLayout.WEST)
        row2.add(statusLabel, BorderLayout.CENTER)
        bottom.add(row2)
        bottom.add(Theme.gap(4))
        bottom.add(seeScreen.apply { alignmentX = 0f })
        root.add(bottom, BorderLayout.SOUTH)
        f.contentPane = root
        f.setSize(410, 580)
        bubble("¡Hola! Cuéntame en qué andas. Puedes escribirme o tocar \"Hablar en vivo\" y charlamos por voz. " +
            "Puedo buscar en internet y mostrarte aquí lo que encuentre, abrir tus programas, leerte la agenda y, si me dejas, " +
            "mirar tu pantalla para ayudarte con lo que tengas abierto.", mine = false)
        return f
    }

    private fun small(text: String, icon: Ico.Kind? = null, action: () -> Unit) = Theme.button(text, Theme.Kind.SOFT, icon, action).apply {
        font = Theme.font(12f, bold = true); margin = java.awt.Insets(4, 10, 4, 10)
    }

    private fun bubble(text: String, mine: Boolean, links: List<Pair<String, String>> = emptyList()) = SwingUtilities.invokeLater {
        val wrap = JPanel(FlowLayout(if (mine) FlowLayout.RIGHT else FlowLayout.LEFT, 0, 3)).apply { isOpaque = false; alignmentX = 0f }
        val esc = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\n", "<br>")
        val b = object : JLabel("<html><div style='width:250px'>$esc</div></html>") {
            override fun paintComponent(g: Graphics) {
                val g2 = g.create() as Graphics2D
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
                g2.color = if (mine) Theme.GREEN_LIGHT else if (Theme.dark) Color(0x2B, 0x2C, 0x48) else Color(0xEE, 0xE8, 0xFF)
                g2.fillRoundRect(0, 0, width, height, 16, 16)
                g2.dispose()
                super.paintComponent(g)
            }
        }.apply { font = Theme.font(13.5f); foreground = Theme.TEXT; border = BorderFactory.createEmptyBorder(8, 12, 8, 12) }
        if (links.isEmpty()) wrap.add(b) else {
            val col = JPanel().apply { isOpaque = false; layout = BoxLayout(this, BoxLayout.Y_AXIS) }
            b.alignmentX = 0f
            col.add(b)
            col.add(Theme.gap(4))
            col.add(Theme.label("Fuentes:", 12f, Theme.MUTED).apply { alignmentX = 0f })
            for ((title, url) in links.take(5)) {
                val shown = title.ifBlank { url }.let { if (it.length > 44) it.take(42) + "…" else it }
                col.add(small(shown, Ico.Kind.GLOBE) { Win.openUrl(url) }.apply { alignmentX = 0f; toolTipText = url })
                col.add(Box.createVerticalStrut(3))
            }
            wrap.add(col)
        }
        wrap.maximumSize = Dimension(Int.MAX_VALUE, wrap.preferredSize.height)
        messages.add(wrap)
        messages.add(Box.createVerticalStrut(2))
        messages.revalidate(); messages.repaint()
        SwingUtilities.invokeLater { scroll.verticalScrollBar.value = scroll.verticalScrollBar.maximum }
    }

    private var keyCard: JPanel? = null

    /** Tarjeta para pegar la clave: una sola vez en la conversación (antes se repetía en cada mensaje). */
    private fun showKeyCard() {
        keyCard?.let { if (it.parent === messages) { scroll.verticalScrollBar.value = scroll.verticalScrollBar.maximum; return } }
        val card = JPanel().apply { isOpaque = false; layout = BoxLayout(this, BoxLayout.Y_AXIS); alignmentX = 0f }
        keyCard = card
        card.add(Theme.text("Para conversar necesito una clave de Gemini (Google AI Studio). Créala gratis en " +
            "aistudio.google.com/apikey con tu cuenta de Google y pégala aquí. Queda guardada cifrada solo en este computador."))
        val key = JPasswordField(22).apply { font = Theme.font(14f); maximumSize = Dimension(Int.MAX_VALUE, 36); alignmentX = 0f }
        card.add(key)
        card.add(Theme.gap(6))
        card.add(JPanel(FlowLayout(FlowLayout.LEFT, 6, 0)).apply {
            isOpaque = false; alignmentX = 0f
            add(Theme.button("Guardar clave") {
                val k = String(key.password).trim()
                if (k.isNotEmpty()) {
                    key.text = ""
                    if (k.startsWith("sk-ant-")) { Config.anthropicKey = k; refreshChat(); bubble("¡Listo! Ya podemos hablar.", mine = false) }
                    else {
                        bubble("Revisando la clave…", mine = false)
                        Thread { bubble(try { Gemini.setup(k) } catch (e: Exception) { "No pude comprobar la clave: ${e.message}" }, mine = false) }
                            .apply { isDaemon = true; start() }
                    }
                }
            })
            add(Theme.button("Crear la clave", Theme.Kind.SOFT, Ico.Kind.GLOBE) { Win.openUrl("https://aistudio.google.com/apikey") })
        })
        card.maximumSize = Dimension(Int.MAX_VALUE, card.preferredSize.height)
        messages.add(card)
        messages.revalidate(); messages.repaint()
    }

    private fun setState(s: State, label: String) {
        state = s
        SwingUtilities.invokeLater { statusLabel.text = label }
    }

    // ---------- Escribir ----------

    private fun sendTyped() {
        val t = input.text.trim()
        if (t.isEmpty()) return
        input.text = ""
        if (!Ai.ready) { showKeyCard(); return }
        bubble(t, mine = true)
        Thread {
            setState(State.THINKING, "Pensando…")
            val reply = ask(t)
            bubble(reply.text, mine = false, links = reply.links)
            setState(State.IDLE, "")
        }.apply { isDaemon = true; start() }
    }

    /** Se llama al guardar una clave nueva: empieza la conversación con la IA de esa clave. */
    fun keyChanged() = SwingUtilities.invokeLater { refreshChat() }

    /** Si cambió la clave (de Claude a Gemini o al revés), empieza una conversación nueva con la otra IA. */
    private fun refreshChat() {
        if (chatIsGemini != Ai.usesGemini) { chat = Ai.newChat(); chatIsGemini = Ai.usesGemini }
    }

    /** Foto de la pantalla (JPEG, máximo 1280 px de ancho), solo si la persona lo permitió. */
    private fun screenshot(): ByteArray? {
        if (!Config.aiSeeScreen || !Ai.usesGemini) return null
        return try {
            val r = java.awt.Rectangle(java.awt.Toolkit.getDefaultToolkit().screenSize)
            val shot = java.awt.Robot().createScreenCapture(r)
            val scale = minOf(1.0, 1280.0 / shot.width)
            val w = (shot.width * scale).toInt(); val h = (shot.height * scale).toInt()
            val small = java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_RGB)
            small.createGraphics().apply {
                setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
                drawImage(shot, 0, 0, w, h, null); dispose()
            }
            java.io.ByteArrayOutputStream().also { javax.imageio.ImageIO.write(small, "jpg", it) }.toByteArray()
        } catch (e: Exception) { Log.w("pantalla: ${e.message}"); null }
    }

    private fun ask(t: String): Ai.Reply = try {
        refreshChat()
        chat.send(t, screenshot()) { tool ->
            setState(State.THINKING, if (tool == "buscar_web") "Buscando en internet…" else "Usando: ${tool.replace('_', ' ')}…")
        }
    } catch (e: Exception) {
        Log.w("IA: ${e.message}")
        val m = e.message.orEmpty()
        val code = (e as? Gemini.ApiError)?.code ?: 0
        Ai.Reply(when {
            code == 400 && m.contains("API key", true) -> "La clave de Gemini no sirve. Revísala y pégala de nuevo."
            code == 403 || m.contains("401") || m.contains("authentication", true) -> "La clave de la IA no sirve. Revísala y pégala de nuevo."
            code == 429 -> "Gemini dice que hice demasiadas preguntas seguidas. Espera un minuto y seguimos."
            m.contains("credit", true) || m.contains("billing", true) -> "La cuenta de la IA no tiene saldo."
            else -> "No pude conectarme con la IA (¿hay internet?)."
        })
    }

    /** Habla con la voz natural de Gemini; si no se puede, con la voz de Windows. */
    private fun speak(text: String) {
        val clean = text.replace(Regex("[*_#`>]+"), "").trim()
        if (Ai.usesGemini && Config.aiNaturalVoice) {
            val pcm = Gemini.speech(clean)
            if (pcm != null) { Mic.play(pcm); return }
        }
        Voice.sayAndWait(clean)
    }

    /** Escucha una frase: con Gemini graba el micrófono y la transcribe; con Claude usa el reconocimiento de Windows. */
    private fun hear(): String {
        if (!Ai.usesGemini) return Listen.once()
        val wav = Mic.record() ?: return ""
        setState(State.THINKING, "Entendiendo…")
        return Gemini.transcribe(wav)
    }

    // ---------- En vivo (voz) ----------

    private val BYE = Regex("\\b(adi[oó]s|chao|hasta luego|det[eé]nte|para de escuchar|termina(r)?|eso es todo)\\b", RegexOption.IGNORE_CASE)

    private fun toggleLive() { if (live) stopLive() else startLive() }

    private fun stopLive() {
        live = false
        Listen.stop(); Voice.stop(); Mic.stop()
        setState(State.IDLE, "")
        SwingUtilities.invokeLater { liveButton.text = "Hablar en vivo"; liveButton.icon = Ico(Ico.Kind.MIC, 16, Color.WHITE) }
    }

    private fun startLive() {
        if (!Ai.ready) { showKeyCard(); return }
        live = true
        SwingUtilities.invokeLater { liveButton.text = "Terminar"; liveButton.icon = Ico(Ico.Kind.STOP, 16, Color.WHITE) }
        Thread {
            var silent = 0
            while (live) {
                setState(State.LISTENING, "Te escucho… (di \"adiós\" para terminar)")
                val heard = try { hear() } catch (e: Listen.NoRecognizer) {
                    bubble(e.message.orEmpty(), mine = false); stopLive(); break
                } catch (e: Mic.NoMic) {
                    bubble(e.message.orEmpty(), mine = false); stopLive(); break
                } catch (e: Exception) { Log.w("escuchar: ${e.message}"); "" }
                if (!live) break
                if (heard.isBlank()) {
                    if (++silent >= 3) { bubble("Me quedo en silencio. Toca la esfera cuando me necesites.", mine = false); stopLive() }
                    continue
                }
                silent = 0
                bubble(heard, mine = true)
                if (BYE.containsMatchIn(heard)) {
                    val bye = "¡Hasta luego! Sigue así."
                    bubble(bye, mine = false); setState(State.SPEAKING, "Hablando…"); speak(bye); stopLive(); break
                }
                setState(State.THINKING, "Pensando…")
                val reply = ask(heard)
                bubble(reply.text, mine = false, links = reply.links)
                if (!live) break
                setState(State.SPEAKING, "Hablando…")
                speak(reply.text)
            }
        }.apply { isDaemon = true; start() }
    }
}
