package com.vidasaludable.desktop

import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.Properties

/**
 * Iniciar sesión con Google y guardar los ajustes en la carpeta privada de la app en Google Drive
 * (appDataFolder: el usuario no la ve y otras apps no pueden leerla).
 *
 * Google exige un "ID de cliente" propio del dueño de la app. Viene en el instalador (secretos de GitHub
 * GOOGLE_CLIENT_ID y GOOGLE_CLIENT_SECRET) o se puede pegar en la pestaña Cuenta.
 * El mismo inicio de sesión sirve para buscar en YouTube (permiso de solo lectura).
 */
object Google {

    /** Al iniciar sesión solo se pide lo básico (correo y la carpeta privada de ajustes). */
    private const val BASIC = "openid email profile https://www.googleapis.com/auth/drive.appdata"
    /** Después, en un segundo paso, el permiso del calendario (y YouTube de solo lectura). */
    private const val EXTRA = "https://www.googleapis.com/auth/calendar.readonly https://www.googleapis.com/auth/youtube.readonly"
    private const val FILE_NAME = "vida-saludable-ajustes.properties"

    private val built: Properties by lazy {
        Properties().apply { Google::class.java.getResourceAsStream("/google.properties")?.use { load(it) } }
    }

    val clientId get() = Config.googleClientId.ifEmpty { built.getProperty("client_id", "") }
    private val clientSecret get() = Config.googleClientSecret.ifEmpty { built.getProperty("client_secret", "") }

    val configured get() = clientId.isNotBlank()
    val signedIn get() = Config.googleRefreshToken.isNotBlank()

    // ---------- Inicio de sesión ----------

    /** Abre el navegador para elegir la cuenta y espera la respuesta (hasta 5 minutos). Devuelve el correo. */
    fun signIn(): String = authorize(BASIC, extra = false)

    /** Segundo paso: pide el permiso del calendario a la cuenta que ya inició sesión (conserva los otros permisos). */
    fun grantCalendar(): String = authorize(EXTRA, extra = true)

    /** Solo comprueba quién es (para cambiar a un perfil de Google): devuelve el correo y no guarda nada. */
    fun identify(hint: String): String = authorize("openid email", extra = false, store = false, hint = hint)

    private fun authorize(scopes: String, extra: Boolean, store: Boolean = true, hint: String = ""): String {
        check(configured) { "Falta el ID de cliente de Google." }
        val verifier = random(48)
        val challenge = b64(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))
        val state = random(16)
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { server ->
            server.soTimeout = 5 * 60_000
            val redirect = "http://127.0.0.1:${server.localPort}"
            val url = "https://accounts.google.com/o/oauth2/v2/auth?" + form(
                "client_id" to clientId, "redirect_uri" to redirect, "response_type" to "code", "scope" to scopes,
                "code_challenge" to challenge, "code_challenge_method" to "S256", "state" to state,
                "access_type" to "offline", "include_granted_scopes" to "true",
                "prompt" to if (extra) "consent" else "consent select_account",
            ) + (if (extra && Config.googleEmail.isNotBlank()) "&login_hint=" + URLEncoder.encode(Config.googleEmail, "UTF-8") else "") +
                (if (hint.isNotBlank()) "&login_hint=" + URLEncoder.encode(hint, "UTF-8") else "")
            Win.openUrl(url)
            val code = server.accept().use { s ->
                val first = s.getInputStream().bufferedReader().readLine() ?: ""
                val query = first.substringAfter("?", "").substringBefore(" ")
                val params = query.split('&').associate {
                    it.substringBefore('=') to URLDecoder.decode(it.substringAfter('=', ""), "UTF-8")
                }
                val ok = params["state"] == state && params["code"] != null
                val page = if (ok) "<h2>Listo: ya puedes volver a Vida Saludable.</h2>" else "<h2>No se pudo iniciar sesión. Vuelve a intentarlo.</h2>"
                val body = "<html><head><meta charset='utf-8'></head><body style='font-family:Segoe UI;text-align:center;padding-top:80px;color:#174537'>$page</body></html>"
                    .toByteArray()
                s.getOutputStream().write(("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n").toByteArray() + body)
                s.getOutputStream().flush()
                if (!ok) error(params["error"] ?: "respuesta inválida")
                params["code"]!!
            }
            val token = post("https://oauth2.googleapis.com/token", form(
                "code" to code, "client_id" to clientId, "client_secret" to clientSecret, "redirect_uri" to redirect,
                "grant_type" to "authorization_code", "code_verifier" to verifier,
            ))
            val access = json(token, "access_token") ?: error("Google no devolvió el acceso.")
            val email = json(get("https://openidconnect.googleapis.com/v1/userinfo", access), "email") ?: ""
            if (!store) return email
            val refresh = json(token, "refresh_token") ?: error("Google no devolvió el permiso permanente.")
            Config.googleRefreshToken = refresh
            Config.googleCalendar = json(token, "scope")?.contains("calendar") == true
            Config.googleEmail = email
            return email
        }
    }

    fun signOut() {
        Config.googleRefreshToken = ""
        Config.googleCalendar = false
        Config.googleEmail = ""
    }

    /** Hay calendario de Google conectado (sesión iniciada y permiso del calendario). */
    val calendarReady get() = signedIn && Config.googleCalendar

    /** Eventos de los calendarios visibles de la cuenta entre [from] y [to] (solo lectura). */
    fun calendarEvents(from: java.time.Instant, to: java.time.Instant): List<Ics.Event> {
        val access = accessToken()
        val cals = (Json.parse(get("https://www.googleapis.com/calendar/v3/users/me/calendarList?minAccessRole=reader", access)) as? Map<*, *>)
            ?.get("items") as? List<*> ?: emptyList<Any>()
        val ids = cals.mapNotNull { it as? Map<*, *> }
            .filter { it["selected"] == true || it["primary"] == true }
            .mapNotNull { it["id"] as? String }.ifEmpty { listOf("primary") }.take(10)
        val zone = java.time.ZoneId.systemDefault()
        fun time(o: Any?): java.time.Instant? {
            val m = o as? Map<*, *> ?: return null
            (m["dateTime"] as? String)?.let { return java.time.OffsetDateTime.parse(it).toInstant() }
            (m["date"] as? String)?.let { return java.time.LocalDate.parse(it).atStartOfDay(zone).toInstant() }
            return null
        }
        val out = mutableListOf<Ics.Event>()
        for (id in ids) {
            val url = "https://www.googleapis.com/calendar/v3/calendars/${URLEncoder.encode(id, "UTF-8")}/events?singleEvents=true" +
                "&orderBy=startTime&maxResults=250&timeMin=" + URLEncoder.encode(from.toString(), "UTF-8") +
                "&timeMax=" + URLEncoder.encode(to.toString(), "UTF-8")
            val items = (Json.parse(get(url, access)) as? Map<*, *>)?.get("items") as? List<*> ?: continue
            for (it in items.mapNotNull { it as? Map<*, *> }) {
                if (it["status"] == "cancelled") continue
                val start = it["start"] as? Map<*, *>
                // Solo eventos con hora (los de "todo el día" no abren alarma), igual que con el enlace iCal.
                if (start?.get("dateTime") == null) continue
                val b = time(start) ?: continue
                val e = time(it["end"]) ?: b.plusSeconds(1800)
                out += Ics.Event((it["id"] as? String).orEmpty(), (it["summary"] as? String).orEmpty().ifBlank { "Evento" },
                    (it["location"] as? String).orEmpty(), (it["description"] as? String).orEmpty(), b, e)
            }
        }
        return out.sortedBy { it.begin }
    }

    /** Clave de la API de YouTube (opcional: si no hay, se busca con la sesión de Google). */
    val youtubeKey get() = Config.youtubeKey.ifEmpty { built.getProperty("api_key", "") }

    fun accessToken(): String {
        val r = try {
            post("https://oauth2.googleapis.com/token", form(
                "client_id" to clientId, "client_secret" to clientSecret, "refresh_token" to Config.googleRefreshToken,
                "grant_type" to "refresh_token",
            ))
        } catch (e: Exception) {
            // Permiso vencido o quitado (p. ej. desde myaccount.google.com): se cierra la sesión para que
            // la app vuelva a mostrar "Iniciar con Google" en vez de fallar en silencio.
            if (e.message.orEmpty().contains("expired", true) || e.message.orEmpty().contains("revoked", true)) signOut()
            throw IllegalStateException("Vuelve a iniciar sesión con Google.", e)
        }
        return json(r, "access_token") ?: error("Vuelve a iniciar sesión con Google.")
    }

    // ---------- Guardar y recuperar ajustes ----------

    private fun findFile(access: String): String? {
        val q = URLEncoder.encode("name='$FILE_NAME'", "UTF-8")
        val r = get("https://www.googleapis.com/drive/v3/files?spaces=appDataFolder&fields=files(id)&q=$q", access)
        return json(r, "id")
    }

    /** Sube los ajustes a la cuenta de Google. */
    fun backup() {
        val access = accessToken()
        val content = Config.exportBackup().toByteArray(Charsets.UTF_8)
        val id = findFile(access)
        if (id == null) {
            val boundary = "vs" + random(12)
            val meta = """{"name":"$FILE_NAME","parents":["appDataFolder"]}"""
            val body = ByteArrayOutputStream().apply {
                write("--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$meta\r\n--$boundary\r\nContent-Type: text/plain\r\n\r\n".toByteArray())
                write(content)
                write("\r\n--$boundary--\r\n".toByteArray())
            }.toByteArray()
            request("POST", "https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart", access,
                "multipart/related; boundary=$boundary", body)
        } else {
            request("PATCH", "https://www.googleapis.com/upload/drive/v3/files/$id?uploadType=media", access, "text/plain", content)
        }
        Config.lastBackup = LocalDateTime.now().format(DateTimeFormatter.ofPattern("d/M/yyyy h:mm a"))
    }

    /** Trae los ajustes guardados. Devuelve false si todavía no hay nada guardado. */
    fun restore(): Boolean {
        val access = accessToken()
        val id = findFile(access) ?: return false
        Config.importBackup(get("https://www.googleapis.com/drive/v3/files/$id?alt=media", access))
        return true
    }

    // ---------- HTTP mínimo ----------

    fun get(url: String, access: String?) = request("GET", url, access, null, null)

    private fun post(url: String, body: String) =
        request("POST", url, null, "application/x-www-form-urlencoded", body.toByteArray())

    private fun request(method: String, url: String, access: String?, type: String?, body: ByteArray?): String {
        val c = URI(url).toURL().openConnection() as HttpURLConnection
        if (method == "PATCH") { c.requestMethod = "POST"; c.setRequestProperty("X-HTTP-Method-Override", "PATCH") }
        else c.requestMethod = method
        c.connectTimeout = 15000; c.readTimeout = 30000
        access?.let { c.setRequestProperty("Authorization", "Bearer $it") }
        if (body != null) {
            c.doOutput = true
            c.setRequestProperty("Content-Type", type)
            c.outputStream.use { it.write(body) }
        }
        val code = c.responseCode
        val text = (if (code in 200..299) c.inputStream else c.errorStream)?.use { String(it.readAllBytes(), Charsets.UTF_8) } ?: ""
        if (code !in 200..299) {
            Log.w("Google $method ${url.substringBefore('?')}: $code $text")
            error(json(text, "error_description") ?: json(text, "message") ?: "Google respondió $code")
        }
        return text
    }

    private fun form(vararg pairs: Pair<String, String>) =
        pairs.joinToString("&") { "${it.first}=" + URLEncoder.encode(it.second, "UTF-8") }

    /** Lee un valor de texto simple de una respuesta JSON. */
    fun json(text: String, key: String): String? =
        Regex("\"" + Regex.escape(key) + "\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").find(text)?.groupValues?.get(1)

    private fun random(bytes: Int) = b64(ByteArray(bytes).also { SecureRandom().nextBytes(it) })
    private fun b64(b: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(b)
}
