package com.vidasaludable.desktop

import java.awt.BorderLayout
import java.awt.CardLayout
import java.awt.Color
import java.awt.Cursor
import java.awt.Dimension
import java.awt.GradientPaint
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.RadialGradientPaint
import java.awt.RenderingHints
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.geom.Ellipse2D
import java.awt.geom.Path2D
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.Properties
import javax.swing.BorderFactory
import javax.swing.BoxLayout
import javax.swing.JDialog
import javax.swing.JFrame
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.JPasswordField
import javax.swing.SwingUtilities

/**
 * Lo primero al abrir la app, como cualquier app: una imagen con el propósito de Vida Saludable, correo y
 * contraseña, y debajo "Iniciar con Google". Después de entrar con Google se piden, en un segundo paso,
 * los permisos de Google (el calendario).
 */
object Welcome {

    val needed get() = !Google.signedIn && !Config.accountSignedIn && Config.facebookName.isBlank()

    fun show(owner: JFrame?) {
        val d = JDialog(owner, "Vida Saludable", true)
        d.setIconImage(Tray.icon)
        val cards = CardLayout()
        val root = JPanel(cards).apply { background = Theme.BG }

        // ---------- Paso 1: iniciar sesión ----------
        val login = JPanel(BorderLayout()).apply { background = Theme.BG }
        login.add(Hero(), BorderLayout.NORTH)
        val form = JPanel().apply { isOpaque = false; layout = BoxLayout(this, BoxLayout.Y_AXIS); border = BorderFactory.createEmptyBorder(18, 34, 22, 34) }
        val title = Theme.label("Iniciar sesión", 21f, Theme.TEXT, bold = true)
        val email = Theme.field(Config.accountEmail, 24)
        val pass = JPasswordField(24).apply { font = Theme.font(14f); background = Theme.CARD; foreground = Theme.TEXT; caretColor = Theme.TEXT }
        val pass2 = JPasswordField(24).apply { font = Theme.font(14f); background = Theme.CARD; foreground = Theme.TEXT; caretColor = Theme.TEXT }
        pass.border = email.border; pass2.border = email.border
        val pass2Label = Theme.label("Repite la contraseña", 13f, Theme.MUTED)
        val status = Theme.label(" ", 13f, Theme.MUTED)
        fun busy(text: String, bad: Boolean = false) = SwingUtilities.invokeLater { status.text = text; status.foreground = if (bad) Theme.RED else Theme.MUTED }
        var creating = Config.accountEmail.isBlank()
        val enter = Theme.button("", Theme.Kind.PRIMARY)
        val switch = JLabel().apply { font = Theme.font(13f); foreground = Theme.BLUE; cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR); alignmentX = 0f }
        fun mode() {
            title.text = if (creating) "Crea tu cuenta" else "Iniciar sesión"
            enter.text = if (creating) "Crear cuenta" else "Iniciar sesión"
            switch.text = if (creating) "<html>¿Ya tienes cuenta? <u>Inicia sesión</u></html>" else "<html>¿No tienes cuenta? <u>Créala aquí</u></html>"
            pass2Label.isVisible = creating; pass2.isVisible = creating
            status.text = " "
            form.revalidate(); form.repaint()
        }
        switch.addMouseListener(object : MouseAdapter() { override fun mouseClicked(e: MouseEvent) { creating = !creating; mode() } })

        fun finish() = SwingUtilities.invokeLater { cards.show(root, "permisos") }

        enter.addActionListener {
            val e = email.text.trim().lowercase()
            val p = String(pass.password)
            when {
                !Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$").matches(e) -> busy("Escribe un correo válido.", true)
                p.length < 6 -> busy("La contraseña debe tener al menos 6 caracteres.", true)
                creating && p != String(pass2.password) -> busy("Las contraseñas no coinciden.", true)
                creating -> {
                    if (Config.accountEmail.isNotBlank() && Config.accountEmail != e && !Pin.ask(d, "Cambiar la cuenta de este computador pide PIN")) return@addActionListener
                    Account.create(e, p)
                    d.dispose()
                }
                Config.accountEmail.isBlank() || Config.accountEmail != e -> busy("Ese correo no tiene cuenta en este computador. Créala abajo.", true)
                !Account.check(p) -> busy("Contraseña incorrecta.", true)
                else -> { Config.accountSignedIn = true; d.dispose() }
            }
        }
        pass.addActionListener { enter.doClick() }

        val google = Theme.button("Iniciar con Google", Theme.Kind.SOFT).apply { icon = GoogleMark(20) }
        google.addActionListener {
            if (!Google.configured) { busy("El inicio con Google aún no está activado en este instalador (falta el ID de cliente).", true); return@addActionListener }
            busy("Se abrió Google en tu navegador: elige tu cuenta…")
            Thread {
                try {
                    val mail = Google.signIn()
                    try { if (!Google.restore()) Google.backup() } catch (_: Exception) {}
                    busy("¡Listo, $mail!")
                    if (Google.calendarReady) SwingUtilities.invokeLater { d.dispose() } else finish()
                } catch (ex: Exception) { busy("No se pudo: ${ex.message}", true) }
            }.apply { isDaemon = true; start() }
        }

        form.add(title)
        form.add(Theme.gap(12))
        form.add(Theme.label("Correo", 13f, Theme.MUTED)); form.add(Theme.gap(4)); form.add(email)
        form.add(Theme.gap(10))
        form.add(Theme.label("Contraseña", 13f, Theme.MUTED)); form.add(Theme.gap(4)); form.add(pass)
        form.add(Theme.gap(10))
        form.add(pass2Label); form.add(Theme.gap(4)); form.add(pass2)
        form.add(Theme.gap(14))
        form.add(enter)
        form.add(Theme.gap(8))
        form.add(switch)
        form.add(Theme.gap(14))
        form.add(Or())
        form.add(Theme.gap(14))
        form.add(google)
        form.add(Theme.gap(10))
        form.add(status)
        for (c in listOf(email, pass, pass2, enter, google)) { c.alignmentX = 0f; c.maximumSize = Dimension(Int.MAX_VALUE, 42) }
        for (b in listOf(enter, google)) b.font = Theme.font(15f, bold = true)
        login.add(form, BorderLayout.CENTER)
        mode()

        // ---------- Paso 2: permisos de Google ----------
        val perms = JPanel(BorderLayout()).apply { background = Theme.BG }
        perms.add(Hero(), BorderLayout.NORTH)
        val pb = JPanel().apply { isOpaque = false; layout = BoxLayout(this, BoxLayout.Y_AXIS); border = BorderFactory.createEmptyBorder(22, 34, 22, 34) }
        pb.add(Theme.label("Permisos de Google", 21f, Theme.TEXT, bold = true, icon = Ico.Kind.CALENDAR))
        pb.add(Theme.gap(8))
        pb.add(Theme.text("Para que tu agenda salga a pantalla completa con voz, Vida Saludable necesita ver tu Google Calendar " +
            "(solo lectura: no cambia nada). Google te mostrará el permiso para que lo aceptes."))
        pb.add(Theme.gap(16))
        val pStatus = Theme.label(" ", 13f, Theme.MUTED)
        val allow = Theme.button("Permitir ver mi calendario", Theme.Kind.PRIMARY, Ico.Kind.CALENDAR) {
            pStatus.text = "Se abrió Google en tu navegador: acepta \"Ver tus calendarios\"…"
            Thread {
                try {
                    Google.grantCalendar()
                    Agenda.refresh()
                    SwingUtilities.invokeLater { if (Google.calendarReady) d.dispose() else pStatus.text = "No se marcó el permiso del calendario. Inténtalo de nuevo." }
                } catch (ex: Exception) { SwingUtilities.invokeLater { pStatus.text = "No se pudo: ${ex.message}" } }
            }.apply { isDaemon = true; start() }
        }
        val later = Theme.button("Más tarde", Theme.Kind.SOFT) { d.dispose() }
        for (b in listOf(allow, later)) { b.alignmentX = 0f; b.maximumSize = Dimension(Int.MAX_VALUE, 42); b.font = Theme.font(15f, bold = true) }
        pb.add(allow); pb.add(Theme.gap(10)); pb.add(later); pb.add(Theme.gap(12)); pb.add(pStatus)
        perms.add(pb, BorderLayout.CENTER)

        root.add(login, "inicio")
        root.add(perms, "permisos")
        d.contentPane = root
        d.setSize(500, 780)
        d.minimumSize = Dimension(460, 700)
        d.setLocationRelativeTo(owner)
        d.isVisible = true
    }

    /** Pantalla de inicio: imagen con el propósito de la app. */
    private class Hero : JPanel() {
        init { isOpaque = false; preferredSize = Dimension(500, 250) }
        override fun paintComponent(g0: Graphics) {
            val g = g0.create() as Graphics2D
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
            val w = width.toFloat(); val h = height.toFloat()
            // Cielo de amanecer
            g.paint = GradientPaint(0f, 0f, Theme.GREEN_DARK, 0f, h, Theme.GREEN)
            g.fillRect(0, 0, width, height)
            g.paint = RadialGradientPaint(java.awt.geom.Point2D.Float(w * 0.78f, h * 0.62f), h * 0.55f, floatArrayOf(0f, 1f),
                arrayOf(Color(255, 220, 140, 150), Color(255, 220, 140, 0)))
            g.fillRect(0, 0, width, height)
            g.color = Color(255, 236, 170)
            g.fill(Ellipse2D.Float(w * 0.78f - 34, h * 0.62f - 34, 68f, 68f))
            // Montañas
            g.color = Color(255, 255, 255, 40)
            g.fill(Path2D.Float().apply { moveTo(0f, h); lineTo(0f, h * 0.70f); curveTo(w * 0.2f, h * 0.48f, w * 0.38f, h * 0.62f, w * 0.55f, h * 0.66f)
                curveTo(w * 0.72f, h * 0.70f, w * 0.86f, h * 0.60f, w, h * 0.68f); lineTo(w, h); closePath() })
            g.color = Color(0, 0, 0, 45)
            g.fill(Path2D.Float().apply { moveTo(0f, h); lineTo(0f, h * 0.84f); curveTo(w * 0.3f, h * 0.74f, w * 0.6f, h * 0.92f, w, h * 0.80f); lineTo(w, h); closePath() })
            // Hoja y título
            Ico(Ico.Kind.LEAF, 34, Color.WHITE).paintIcon(this, g, 30, 30)
            g.color = Color.WHITE
            g.font = Theme.font(28f, bold = true)
            g.drawString("Vida Saludable", 74, 58)
            g.font = Theme.font(15f)
            g.color = Color(255, 255, 255, 230)
            g.drawString("Recupera tu tiempo, tu enfoque y tu libertad.", 32, 96)
            // Tres propósitos
            val items = listOf(Ico.Kind.SHIELD to "Protección de contenido +18", Ico.Kind.TIMER to "Menos tiempo en pantallas", Ico.Kind.CALENDAR to "Cumple tu agenda")
            g.font = Theme.font(13.5f, bold = true)
            items.forEachIndexed { i, (k, t) ->
                val y = 122 + i * 30
                g.color = Color(255, 255, 255, 50)
                g.fillRoundRect(30, y, g.fontMetrics.stringWidth(t) + 44, 24, 24, 24)
                Ico(k, 16, Color.WHITE).paintIcon(this, g, 40, y + 4)
                g.color = Color.WHITE
                g.drawString(t, 64, y + 17)
            }
            g.dispose()
        }
    }

    /** Línea con "o" en medio. */
    private class Or : JPanel() {
        init { isOpaque = false; preferredSize = Dimension(10, 18); maximumSize = Dimension(Int.MAX_VALUE, 18); alignmentX = 0f }
        override fun paintComponent(g0: Graphics) {
            val g = g0 as Graphics2D
            g.color = Theme.MUTED
            g.font = Theme.font(13f)
            val tw = g.fontMetrics.stringWidth("o")
            g.drawLine(0, height / 2, width / 2 - tw - 8, height / 2)
            g.drawLine(width / 2 + tw + 8, height / 2, width, height / 2)
            g.drawString("o", width / 2 - tw / 2, height / 2 + 5)
        }
    }

    /** La "G" de colores de Google, dibujada. */
    private class GoogleMark(private val s: Int) : javax.swing.Icon {
        override fun getIconWidth() = s
        override fun getIconHeight() = s
        override fun paintIcon(c: java.awt.Component?, g0: Graphics, x: Int, y: Int) {
            val g = g0.create() as Graphics2D
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            val st = java.awt.BasicStroke(s * 0.18f)
            g.stroke = st
            val m = s * 0.14f; val d = s - 2 * m
            val arcs = listOf(Color(0xEA, 0x43, 0x35) to (45.0 to 100.0), Color(0xFB, 0xBC, 0x05) to (145.0 to 70.0),
                Color(0x34, 0xA8, 0x53) to (215.0 to 95.0), Color(0x42, 0x85, 0xF4) to (310.0 to 50.0))
            for ((col, a) in arcs) { g.color = col; g.draw(java.awt.geom.Arc2D.Float(x + m, y + m, d, d, a.first.toFloat(), a.second.toFloat(), java.awt.geom.Arc2D.OPEN)) }
            g.color = Color(0x42, 0x85, 0xF4)
            g.fill(java.awt.geom.Rectangle2D.Float(x + s / 2f, y + s / 2f - s * 0.09f, s / 2f - m + s * 0.09f, s * 0.18f))
            g.dispose()
        }
    }
}

/** Cuenta propia de la app: correo y contraseña guardados en este computador (la contraseña, como huella). */
object Account {

    private fun hash(pass: String, salt: ByteArray): ByteArray {
        val spec = javax.crypto.spec.PBEKeySpec(pass.toCharArray(), salt, 120_000, 256)
        return javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }

    fun create(email: String, pass: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        Config.accountEmail = email
        Config.accountHash = Base64.getEncoder().encodeToString(salt) + ":" + Base64.getEncoder().encodeToString(hash(pass, salt))
        Config.accountSignedIn = true
    }

    fun check(pass: String): Boolean = check(Config.accountHash, pass)

    /** Comprueba la contraseña contra una huella guardada (también la de otro perfil). */
    fun check(stored: String, pass: String): Boolean {
        val parts = stored.split(':')
        if (parts.size != 2) return false
        val salt = Base64.getDecoder().decode(parts[0])
        return MessageDigest.isEqual(hash(pass, salt), Base64.getDecoder().decode(parts[1]))
    }

    fun signOut() { Config.accountSignedIn = false }
}

/** Inicio de sesión con Facebook (OAuth con PKCE, sin secreto). Solo identifica a la persona: nombre y correo. */
object Facebook {

    private const val PORT = 53682
    private const val REDIRECT = "http://localhost:$PORT/"

    private val built: Properties by lazy {
        Properties().apply { Facebook::class.java.getResourceAsStream("/google.properties")?.use { load(it) } }
    }
    val appId get() = built.getProperty("facebook_app_id", "").trim()

    fun signIn(): String {
        val verifier = rnd(48)
        val challenge = b64(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))
        val state = rnd(16)
        ServerSocket(PORT, 1, InetAddress.getLoopbackAddress()).use { server ->
            server.soTimeout = 5 * 60_000
            Win.openUrl("https://www.facebook.com/v19.0/dialog/oauth?" + form(
                "client_id" to appId, "redirect_uri" to REDIRECT, "state" to state, "response_type" to "code",
                "scope" to "public_profile,email", "code_challenge" to challenge, "code_challenge_method" to "S256",
            ))
            val code = server.accept().use { s ->
                val first = s.getInputStream().bufferedReader().readLine() ?: ""
                val params = first.substringAfter("?", "").substringBefore(" ").split('&').associate {
                    it.substringBefore('=') to URLDecoder.decode(it.substringAfter('=', ""), "UTF-8")
                }
                val ok = params["state"] == state && params["code"] != null
                val body = ("<html><head><meta charset='utf-8'></head><body style='font-family:Segoe UI;text-align:center;padding-top:80px'>" +
                    (if (ok) "<h2>Listo: ya puedes volver a Vida Saludable.</h2>" else "<h2>No se pudo iniciar sesión.</h2>") + "</body></html>").toByteArray()
                s.getOutputStream().write(("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n").toByteArray() + body)
                if (!ok) error(params["error_description"] ?: "respuesta inválida")
                params["code"]!!
            }
            val token = get("https://graph.facebook.com/v19.0/oauth/access_token?" + form(
                "client_id" to appId, "redirect_uri" to REDIRECT, "code_verifier" to verifier, "code" to code))
            val access = Google.json(token, "access_token") ?: error("Facebook no devolvió el acceso.")
            val me = get("https://graph.facebook.com/me?fields=name,email&access_token=" + URLEncoder.encode(access, "UTF-8"))
            val name = Google.json(me, "name") ?: "tu cuenta"
            Config.facebookName = name
            Config.facebookEmail = Google.json(me, "email").orEmpty()
            return name
        }
    }

    private fun get(url: String): String {
        val c = URI(url).toURL().openConnection() as java.net.HttpURLConnection
        c.connectTimeout = 15000; c.readTimeout = 20000
        val ok = c.responseCode in 200..299
        val text = (if (ok) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (!ok) error(Google.json(text, "message") ?: "Facebook respondió ${c.responseCode}")
        return text
    }

    private fun form(vararg pairs: Pair<String, String>) = pairs.joinToString("&") { "${it.first}=" + URLEncoder.encode(it.second, "UTF-8") }
    private fun rnd(bytes: Int) = b64(ByteArray(bytes).also { SecureRandom().nextBytes(it) })
    private fun b64(b: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(b)
}
