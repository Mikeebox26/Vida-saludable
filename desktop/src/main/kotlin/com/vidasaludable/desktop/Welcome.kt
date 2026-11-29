package com.vidasaludable.desktop

import java.awt.BorderLayout
import java.awt.Color
import java.awt.Dimension
import java.awt.FlowLayout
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
import javax.swing.JPanel
import javax.swing.SwingUtilities

/**
 * Lo primero al abrir la app: iniciar sesión o registrarse con Google (o Facebook). Con Google los ajustes se
 * guardan en la cuenta y se recuperan en otro computador; Facebook solo identifica a la persona.
 */
object Welcome {

    val needed get() = !Google.signedIn && Config.facebookName.isBlank()

    fun show(owner: JFrame?) {
        val d = JDialog(owner, "Bienvenido a Vida Saludable", true)
        d.setIconImage(Tray.icon)
        val root = JPanel(BorderLayout(0, 16)).apply { background = Theme.BG; border = BorderFactory.createEmptyBorder(22, 24, 22, 24) }
        val banner = Theme.Banner(BorderLayout())
        val bt = JPanel().apply { isOpaque = false; layout = BoxLayout(this, BoxLayout.Y_AXIS) }
        bt.add(Theme.label("Vida Saludable", 28f, Color.WHITE, bold = true, icon = Ico.Kind.LEAF))
        bt.add(Theme.gap(6))
        bt.add(Theme.label("Disciplina, enfoque y una vida plena.", 15f, Color(255, 255, 255, 220)))
        banner.add(bt, BorderLayout.CENTER)
        root.add(banner, BorderLayout.NORTH)

        val body = JPanel().apply { isOpaque = false; layout = BoxLayout(this, BoxLayout.Y_AXIS) }
        body.add(Theme.label("Inicia sesión o crea tu cuenta", 19f, Theme.TEXT, bold = true))
        body.add(Theme.gap(4))
        body.add(Theme.text("Con tu cuenta se guardan tu PIN, límites, palabras, sitios bloqueados y temas, y se conecta tu calendario. " +
            "Si es tu primera vez, se crea sola al entrar."))
        val status = Theme.label(" ", 13.5f, Theme.MUTED)
        fun busy(text: String) = SwingUtilities.invokeLater { status.text = text }

        val google = Theme.button("Continuar con Google", Theme.Kind.BLUE, Ico.Kind.USER) {
            if (!Google.configured) { busy("El inicio con Google aún no está activado en este instalador (falta el ID de cliente)."); return@button }
            busy("Se abrió Google en tu navegador: elige tu cuenta y acepta los permisos…")
            Thread {
                try {
                    val email = Google.signIn()
                    try { if (!Google.restore()) Google.backup() } catch (_: Exception) {}
                    busy("¡Listo, $email!")
                    SwingUtilities.invokeLater { d.dispose() }
                } catch (e: Exception) { busy("No se pudo: ${e.message}") }
            }.apply { isDaemon = true; start() }
        }
        val facebook = Theme.button("Continuar con Facebook", Theme.Kind.PRIMARY, Ico.Kind.USER) {
            if (Facebook.appId.isBlank()) { busy("El inicio con Facebook aún no está activado en este instalador (falta el ID de la app)."); return@button }
            busy("Se abrió Facebook en tu navegador…")
            Thread {
                try {
                    val name = Facebook.signIn()
                    busy("¡Listo, $name!")
                    SwingUtilities.invokeLater { d.dispose() }
                } catch (e: Exception) { busy("No se pudo: ${e.message}") }
            }.apply { isDaemon = true; start() }
        }.apply { background = Color(0x18, 0x77, 0xF2) }
        for (b in listOf(google, facebook)) {
            b.alignmentX = 0f; b.maximumSize = Dimension(Int.MAX_VALUE, 46); b.font = Theme.font(15.5f, bold = true)
            body.add(Theme.gap(10)); body.add(b)
        }
        body.add(Theme.gap(12))
        body.add(status)
        root.add(body, BorderLayout.CENTER)
        root.add(JPanel(FlowLayout(FlowLayout.RIGHT, 0, 0)).apply {
            isOpaque = false
            add(Theme.button("Ahora no", Theme.Kind.SOFT) { d.dispose() })
        }, BorderLayout.SOUTH)
        d.contentPane = root
        d.setSize(520, 520)
        d.setLocationRelativeTo(owner)
        d.isVisible = true
    }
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
