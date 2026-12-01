package com.vidasaludable.desktop

import com.vidasaludable.app.ExplicitText
import java.net.HttpURLConnection
import java.net.URI
import java.util.Base64

/**
 * Gemini (Google AI Studio) para la esfera de IA: conversación con herramientas de la app, búsqueda en
 * internet con fuentes, transcripción de voz y voz natural. La clave la pone la persona en la app y se guarda
 * cifrada (Secret); nunca está en el código.
 */
object Gemini {

    private const val BASE = "https://generativelanguage.googleapis.com/v1beta/models/"

    /**
     * Respaldo solo si no se pudo leer la lista de modelos de la clave. Google apagó los 2.0 (junio 2026) y desde
     * septiembre 2026 los 2.5 solo sirven a quien ya los usaba (a una clave nueva le dan 404): por eso van al final.
     */
    private val FALLBACK_CHAT = listOf("gemini-flash-latest", "gemini-3.8-flash", "gemini-3.6-flash", "gemini-3-flash-preview", "gemini-2.5-flash")
    private val FALLBACK_LITE = listOf("gemini-flash-lite-latest", "gemini-3.5-flash-lite", "gemini-3.1-flash-lite", "gemini-2.5-flash-lite")
    private val FALLBACK_TTS = listOf("gemini-3.8-flash-lite-tts", "gemini-3.8-flash-tts", "gemini-2.5-flash-preview-tts")

    /** Google está saturado o hubo un fallo pasajero: vale la pena reintentar u otro modelo. */
    fun busy(e: Throwable) = (e as? ApiError)?.code in setOf(429, 500, 502, 503, 504) ||
        e is java.net.SocketTimeoutException || e.message.orEmpty().contains("overloaded", true) || e.message.orEmpty().contains("high demand", true)

    /** El modelo no existe o esta clave ya no puede usarlo (el error 404 que veía la persona). */
    fun modelGone(e: Throwable): Boolean {
        val code = (e as? ApiError)?.code ?: return false
        val m = e.message.orEmpty()
        return code == 404 || (code in setOf(400, 403) && m.contains("model", true) && !m.contains("API key", true))
    }

    val ready get() = Config.geminiKey.isNotBlank()

    class ApiError(val code: Int, msg: String) : Exception(msg)

    // ---------- Modelos disponibles para la clave ----------

    /** Modelos que la clave puede usar (se lee una vez de Google); null si todavía no se sabe. */
    @Volatile private var available: Set<String>? = null
    @Volatile private var availableKey = ""
    /** Modelos que respondieron 404 en esta sesión: no se vuelven a probar (cada intento fallido sumaba segundos). */
    private val dead = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    /** Modelos que no aceptan los ajustes de pensamiento. */
    private val noThinking = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    /** El último modelo que respondió bien para cada uso: se prueba primero. */
    private val lastGood = java.util.concurrent.ConcurrentHashMap<Kind, String>()

    enum class Kind { CHAT, FAST }

    private fun listModels(key: String): Pair<Int, String> {
        val c = URI("https://generativelanguage.googleapis.com/v1beta/models?pageSize=1000").toURL().openConnection() as HttpURLConnection
        c.connectTimeout = 10000; c.readTimeout = 15000
        c.setRequestProperty("x-goog-api-key", key)
        val code = c.responseCode
        val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        return code to text
    }

    /** Nombres de los modelos que generan contenido con esta clave. */
    private fun parseNames(text: String): Set<String> =
        ((Json.parse(text) as? Map<*, *>)?.get("models") as? List<*>).orEmpty().mapNotNull { it as? Map<*, *> }
            .filter { m -> (m["supportedGenerationMethods"] as? List<*>)?.any { it == "generateContent" } ?: true }
            .mapNotNull { it["name"]?.toString()?.removePrefix("models/") }.toSet()

    private fun models(): Set<String>? {
        val key = Config.geminiKey
        if (available != null && availableKey == key) return available
        return try {
            val (code, text) = listModels(key)
            if (code !in 200..299) null else parseNames(text).also { available = it; availableKey = key; dead.clear() }
        } catch (e: Exception) { Log.w("lista de modelos de Gemini: ${e.message}"); null }
    }

    /** Número de versión del nombre (gemini-3.8-flash → 3.8); los alias "latest" cuentan como los más nuevos. */
    private fun version(name: String): Double =
        if (name.contains("latest")) 99.0 else Regex("gemini-(\\d+(?:\\.\\d+)?)").find(name)?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0

    private val SKIP = Regex("tts|image|live|embedding|audio|native|robotics|computer|thinking|exp|learnlm|gemma|veo|imagen", RegexOption.IGNORE_CASE)

    /** Ordena: versión más nueva primero; a igual versión, la estable antes que la "preview". */
    private fun rank(names: Collection<String>) =
        names.sortedWith(compareByDescending<String> { version(it) }.thenBy { if (it.contains("preview")) 1 else 0 }.thenBy { it.length })

    /** Modelos para conversar (Flash) o para tareas rápidas como transcribir (Flash-Lite primero). */
    fun candidates(kind: Kind): List<String> {
        val names = models()
        val (flash, lite) = if (names == null) FALLBACK_CHAT to FALLBACK_LITE else {
            val ok = names.filter { it.startsWith("gemini") && it.contains("flash") && !SKIP.containsMatchIn(it) }
            rank(ok.filter { !it.contains("lite") }) to rank(ok.filter { it.contains("lite") })
        }
        val order = if (kind == Kind.CHAT) flash + lite else lite + flash
        val list = (listOfNotNull(lastGood[kind]) + order).distinct().filter { it !in dead }
        return list.ifEmpty { (if (kind == Kind.CHAT) FALLBACK_CHAT + FALLBACK_LITE else FALLBACK_LITE + FALLBACK_CHAT).filter { it !in dead } }
    }

    /** Modelos de voz natural: Flash-Lite TTS (el más rápido) primero. */
    fun ttsModels(): List<String> {
        val names = models() ?: return FALLBACK_TTS.filter { it !in dead }
        val tts = names.filter { it.startsWith("gemini") && it.contains("tts") }
        return tts.sortedWith(compareByDescending<String> { version(it) }.thenBy { if (it.contains("lite")) 0 else 1 }
            .thenBy { if (it.contains("preview")) 1 else 0 }).filter { it !in dead }
    }

    /**
     * Deja el asistente listo con una clave nueva: comprueba que sirve, mira qué modelos permite la clave,
     * elige el mejor para conversar, activa la voz natural si está disponible y muestra la esfera.
     * La clave solo se guarda (cifrada) si funciona. Devuelve un mensaje para la persona.
     */
    fun setup(key: String): String {
        val (code, text) = listModels(key)
        if (code !in 200..299) {
            val msg = ((Json.parse(text) as? Map<*, *>)?.get("error") as? Map<*, *>)?.get("message")?.toString() ?: "HTTP $code"
            return if (code == 400 || code == 403) "Esa clave no funciona (Google dice: $msg). Revisa que la copiaste completa." else "No pude comprobar la clave: $msg"
        }
        val oldKey = Config.geminiKey; val oldModel = Config.geminiModel
        Config.geminiKey = key
        available = parseNames(text); availableKey = key; dead.clear(); lastGood.clear()
        // Prueba de verdad: una conversación con las herramientas de la app, igual que en la esfera.
        val hello = try {
            Ai.GeminiChat().send("Hola, responde solo: listo").text
        } catch (e: Exception) {
            Log.w("prueba de Gemini: ${e.message}")
            if (busy(e)) {
                // La clave sí sirve (Google la aceptó); solo está saturado ahora. Se deja guardada.
                Config.showOrb = true; AiOrb.show(); AiOrb.keyChanged()
                return "Tu clave funciona y quedó guardada, pero Gemini está saturado en este momento. " +
                    "La esfera ya está lista: escríbele en un minuto."
            }
            Config.geminiKey = oldKey; Config.geminiModel = oldModel
            return "La clave abre Gemini, pero la conversación falló. " + explain(e)
        }
        val chat = Config.geminiModel
        Log.w("prueba de Gemini con $chat: ${hello.take(40)}")
        val voice = ttsModels().isNotEmpty()
        Config.aiNaturalVoice = voice
        Config.showOrb = true
        AiOrb.show()
        AiOrb.keyChanged()
        return "¡Asistente listo y probado! Usa $chat" + (if (voice) " con voz natural" else "") +
            ". Puedes escribirle o hablarle desde la esfera abajo a la derecha, pedirle que abra Crece TV u otras partes de " +
            "Vida Saludable, que busque en Brave o Chrome y, si lo activas, que vea tu pantalla."
    }

    /** Ajustes de conversación: respuestas cortas y rápidas. */
    fun chatConfig(): Map<String, Any?> = mapOf("temperature" to 0.8, "maxOutputTokens" to 1024)

    /**
     * Ajusta el pedido al modelo para que responda rápido: en 2.5 Flash se apaga el "pensamiento"
     * (thinkingBudget 0); en Gemini 3 o más nuevo se pide el mínimo (thinkingLevel) y se quita la temperatura,
     * que Google ya no recomienda cambiar en esos modelos.
     */
    private fun tuned(body: Map<String, Any?>, model: String): Map<String, Any?> {
        val cfg = (body["generationConfig"] as? Map<*, *>)?.entries?.associate { it.key.toString() to it.value }.orEmpty().toMutableMap()
        val v = version(model)
        if (v >= 3) cfg.remove("temperature")
        if (model !in noThinking) when {
            model.startsWith("gemini-2.5-flash") -> cfg["thinkingConfig"] = mapOf("thinkingBudget" to 0)
            v >= 3 -> cfg["thinkingConfig"] = mapOf("thinkingLevel" to "minimal")
        }
        return if (cfg.isEmpty()) body - "generationConfig" else body + ("generationConfig" to cfg)
    }

    /** Explica un error de Gemini en palabras simples, con lo que dijo Google. */
    fun explain(e: Throwable): String {
        val code = (e as? ApiError)?.code ?: 0
        val m = e.message.orEmpty()
        return when {
            code == 400 && m.contains("API key", true) -> "La clave de Gemini no sirve. Revísala y pégala de nuevo."
            modelGone(e) -> "Ninguno de los modelos de Gemini que probé está disponible para tu clave (Google respondió $code: $m). " +
                "Vuelve a pegar la clave en el asistente para que revise de nuevo qué modelos tienes."
            code == 401 || code == 403 -> "Google no aceptó la clave ($m). Revisa que la copiaste completa."
            code == 429 && (m.contains("quota", true) || m.contains("exhausted", true)) ->
                "Se acabó el uso gratis de Gemini por ahora (cuota de tu clave). Espera un rato o mañana se renueva."
            busy(e) -> "Gemini está saturado en este momento (mucha gente usándolo). Probé de nuevo y con otros modelos, " +
                "pero todos estaban ocupados. Inténtalo en un minuto."
            code in 400..599 -> "Gemini respondió con un error $code: $m"
            e is java.net.UnknownHostException || e is java.net.ConnectException || e is java.net.SocketTimeoutException ->
                "No pude llegar a Gemini (${e.javaClass.simpleName}). Revisa el internet."
            else -> "No pude hablar con Gemini: ${m.ifBlank { e.javaClass.simpleName }}"
        }
    }

    /**
     * POST al mejor modelo disponible. Si uno ya no existe (404) se anota y no se vuelve a probar; si está
     * saturado se pasa al siguiente. Al final se informa el error más útil (saturado antes que 404).
     */
    fun generate(body: Map<String, Any?>, kind: Kind = Kind.CHAT): Map<*, *> {
        var busyErr: Exception? = null
        var goneErr: Exception? = null
        for (round in 0 until 2) {
            val models = candidates(kind)
            for (m in models) {
                for (attempt in 0 until (if (m == models.first()) 2 else 1)) {
                    try {
                        val r = post(m, tuned(body, m))
                        if (lastGood[kind] != m) { lastGood[kind] = m; if (kind == Kind.CHAT) Config.geminiModel = m }
                        return r
                    } catch (e: Exception) {
                        val code = (e as? ApiError)?.code ?: 0
                        val msg = e.message.orEmpty()
                        if (code == 400 && (msg.contains("thinking", true) || msg.contains("minimal", true)) && m !in noThinking) {
                            // Este modelo no acepta el ajuste de pensamiento: se repite sin él.
                            noThinking += m
                            try { return post(m, tuned(body, m)).also { lastGood[kind] = m } } catch (e2: Exception) { if (!busy(e2) && !modelGone(e2)) throw e2 }
                            break
                        }
                        if (modelGone(e)) {
                            Log.w("Gemini $m no disponible ($code): ${msg.take(100)}")
                            dead += m; if (lastGood[kind] == m) lastGood.remove(kind)
                            goneErr = e; break
                        }
                        if (!busy(e)) throw e
                        busyErr = e
                        Log.w("Gemini $m ocupado ($code): ${msg.take(80)}")
                        if (attempt == 0) Thread.sleep(800)
                    }
                }
            }
            if (busyErr == null) {
                // Todo dio 404: puede que la lista de modelos haya cambiado; se vuelve a leer una vez.
                if (round == 0) { available = null; continue }
            } else if (round == 0) Thread.sleep(2500)
        }
        throw busyErr ?: goneErr ?: ApiError(0, "sin modelo")
    }

    fun post(model: String, body: Map<String, Any?>, readTimeoutMs: Int = 45000): Map<*, *> {
        val c = URI("$BASE$model:generateContent").toURL().openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.doOutput = true
        c.connectTimeout = 10000; c.readTimeout = readTimeoutMs
        c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        c.setRequestProperty("x-goog-api-key", Config.geminiKey)
        c.outputStream.use { it.write(Json.write(body).toByteArray(Charsets.UTF_8)) }
        val code = c.responseCode
        val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        if (code !in 200..299) {
            val msg = ((Json.parse(text) as? Map<*, *>)?.get("error") as? Map<*, *>)?.get("message")?.toString() ?: "HTTP $code"
            throw ApiError(code, msg)
        }
        return Json.parse(text) as? Map<*, *> ?: emptyMap<String, Any>()
    }

    @Suppress("UNCHECKED_CAST")
    fun parts(resp: Map<*, *>): List<Map<String, Any?>> {
        val cand = (resp["candidates"] as? List<*>)?.firstOrNull() as? Map<*, *> ?: return emptyList()
        return ((cand["content"] as? Map<*, *>)?.get("parts") as? List<*>)?.mapNotNull { it as? Map<String, Any?> }.orEmpty()
    }

    fun content(resp: Map<*, *>): Map<*, *>? =
        ((resp["candidates"] as? List<*>)?.firstOrNull() as? Map<*, *>)?.get("content") as? Map<*, *>

    fun text(resp: Map<*, *>) = parts(resp).filter { it["thought"] != true }.mapNotNull { it["text"] as? String }.joinToString("").trim()

    // ---------- Búsqueda en internet con fuentes ----------

    class Found(val answer: String, val links: List<Pair<String, String>>)

    /** Busca con Google (grounding) y devuelve un resumen corto y los enlaces; nada sexual. */
    fun webSearch(query: String): Found {
        if (ExplicitText.isExplicit(query, Config.keywords)) return Found("Esa búsqueda está bloqueada por Vida Saludable.", emptyList())
        val resp = generate(mapOf(
            "contents" to listOf(mapOf("role" to "user", "parts" to listOf(mapOf("text" to
                "Busca en internet y responde en español, en 2 a 4 frases claras: $query")))),
            "tools" to listOf(mapOf("google_search" to emptyMap<String, Any>())),
        ), Kind.FAST)
        val cand = (resp["candidates"] as? List<*>)?.firstOrNull() as? Map<*, *>
        val chunks = ((cand?.get("groundingMetadata") as? Map<*, *>)?.get("groundingChunks") as? List<*>).orEmpty()
        val links = chunks.mapNotNull { (it as? Map<*, *>)?.get("web") as? Map<*, *> }
            .mapNotNull { w -> val u = w["uri"]?.toString() ?: return@mapNotNull null; (w["title"]?.toString() ?: u) to u }
            .filter { !ExplicitText.isExplicit(it.first, Config.keywords) }
            .distinctBy { it.first }.take(5)
        return Found(text(resp).ifBlank { "No encontré nada claro." }, links)
    }

    // ---------- Voz ----------

    /** Transcribe una grabación (WAV) a texto en español. */
    fun transcribe(wav: ByteArray): String {
        val resp = generate(mapOf(
            "contents" to listOf(mapOf("role" to "user", "parts" to listOf(
                mapOf("text" to "Transcribe exactamente lo que dice la persona en este audio (normalmente en español). " +
                    "Responde solo con la transcripción, sin comillas ni comentarios. Si no hay palabras claras, responde con un guion: -"),
                mapOf("inlineData" to mapOf("mimeType" to "audio/wav", "data" to Base64.getEncoder().encodeToString(wav))),
            ))),
            "generationConfig" to mapOf("temperature" to 0),
        ), Kind.CHAT)
        val t = text(resp).trim().trim('"', '“', '”')
        // Frases que los modelos inventan cuando solo hay ruido.
        val junk = Regex("^(-|gracias por ver( el video)?|suscr[ií]bete.*|subt[ií]tulos.*|m[uú]sica|\\[.*\\]|\\(.*\\))\\.?$", RegexOption.IGNORE_CASE)
        return if (t.length < 2 || junk.matches(t)) "" else t
    }

    /** Voces naturales para elegir: la de siempre (Kore) y tres más. */
    val VOICES = listOf(
        "Kore" to "Kore: mujer, clara y firme",
        "Aoede" to "Aoede: mujer, suave y tranquila",
        "Puck" to "Puck: hombre, alegre",
        "Charon" to "Charon: hombre, grave y calmado",
        WINDOWS_VOICE to "Voz de Windows (la más simple, sin internet)",
    )
    const val WINDOWS_VOICE = "Windows"

    /** Busca la voz por nombre o por cómo la describe la persona ("hombre", "suave"...). */
    fun voiceFor(raw: String): String? {
        val q = raw.trim().lowercase()
        if (q.isEmpty()) return null
        VOICES.firstOrNull { it.first.lowercase() == q || q.contains(it.first.lowercase()) }?.let { return it.first }
        return when {
            q.contains("windows") || q.contains("simple") || q.contains("normal") -> WINDOWS_VOICE
            q.contains("grave") || q.contains("calmad") -> "Charon"
            q.contains("alegre") || q.contains("hombre") || q.contains("mascul") -> "Puck"
            q.contains("suave") || q.contains("tranquil") -> "Aoede"
            q.contains("mujer") || q.contains("femen") || q.contains("firme") -> "Kore"
            else -> null
        }
    }

    /** Modelos de voz que no aceptan languageCode. */
    private val noLanguage = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    /**
     * Pedido de voz: español latinoamericano (es-US, el español de América que acepta Gemini TTS) y una instrucción
     * de acento colombiano neutro y pronunciación clara; sin esto algunas voces sonaban con acento norteamericano.
     */
    private fun ttsBody(text: String, voice: String, withLanguage: Boolean): Map<String, Any?> {
        val speech = mutableMapOf<String, Any?>("voiceConfig" to mapOf("prebuiltVoiceConfig" to mapOf("voiceName" to voice)))
        if (withLanguage) speech["languageCode"] = "es-US"
        // Instrucción corta con dos puntos (el formato que documenta Google): una larga la leía en voz alta.
        return mapOf(
            "contents" to listOf(mapOf("parts" to listOf(mapOf("text" to "Dilo con acento colombiano, cálido y claro: $text")))),
            "generationConfig" to mapOf("responseModalities" to listOf("AUDIO"), "speechConfig" to speech),
        )
    }

    /** Audio listo para sonar: PCM de 16 bits, mono, a [rate] Hz. */
    class Audio(val pcm: ByteArray, val rate: Float)

    /**
     * Lee el audio que manda Google según su tipo: PCM crudo ("audio/L16;rate=24000"), o WAV. Otro formato
     * (mp3, ogg…) no se puede tocar como PCM: sonaría como radio dañada, así que se descarta.
     */
    fun decodeAudio(mime: String, bytes: ByteArray): Audio? {
        val m = mime.lowercase()
        if (bytes.size > 44 && String(bytes, 0, 4, Charsets.US_ASCII) == "RIFF") {
            val bb = java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            val channels = bb.getShort(22).toInt(); val rate = bb.getInt(24); val bits = bb.getShort(34).toInt()
            if (bits != 16 || channels != 1) return null
            var i = 12
            while (i + 8 <= bytes.size) {
                val id = String(bytes, i, 4, Charsets.US_ASCII); val len = bb.getInt(i + 4)
                if (id == "data") return Audio(bytes.copyOfRange(i + 8, minOf(bytes.size, i + 8 + len)), rate.toFloat())
                i += 8 + len + (len and 1)
            }
            return null
        }
        if (m.contains("l16") || m.contains("pcm") || m.isBlank()) {
            val rate = Regex("rate=(\\d+)").find(m)?.groupValues?.get(1)?.toFloatOrNull() ?: 24000f
            return Audio(bytes, rate)
        }
        Log.w("voz de Gemini: formato no soportado $mime")
        return null
    }

    /** Voz natural: devuelve el audio, o null si no está disponible (entonces habla la voz de Windows). */
    fun speech(text: String, voice: String = Config.aiVoice): Audio? {
        for (m in ttsModels().take(3)) {
            try {
                val resp = try { post(m, ttsBody(text, voice, m !in noLanguage), readTimeoutMs = 25000) } catch (e: ApiError) {
                    // Si el modelo no acepta el código de idioma, se repite sin él (el acento lo pide la instrucción).
                    if (e.code == 400 && m !in noLanguage && (e.message.orEmpty().contains("language", true))) {
                        noLanguage += m; post(m, ttsBody(text, voice, false), readTimeoutMs = 25000)
                    } else throw e
                }
                val inline = parts(resp).firstNotNullOfOrNull { it["inlineData"] as? Map<*, *> } ?: continue
                val data = inline["data"] as? String ?: continue
                val audio = decodeAudio(inline["mimeType"]?.toString().orEmpty(), Base64.getDecoder().decode(data)) ?: return null
                // Un audio mucho más largo que el texto es basura (repite o hace ruido): mejor la voz de Windows.
                val seconds = audio.pcm.size / 2f / audio.rate
                if (seconds > 4 + text.length * 0.12f) { Log.w("voz de Gemini ($m): audio sospechoso de ${seconds}s para ${text.length} letras"); return null }
                return audio
            } catch (e: Exception) {
                Log.w("voz de Gemini ($m): ${e.message}")
                if (modelGone(e)) { dead += m } else return null
            }
        }
        return null
    }

    /**
     * Parte la respuesta en trozos cortos (frases) para empezar a hablar apenas está listo el primero,
     * en vez de esperar el audio de toda la respuesta.
     */
    fun speechChunks(text: String, max: Int = 160): List<String> {
        val sentences = text.split(Regex("(?<=[.!?…:;])\\s+")).map { it.trim() }.filter { it.isNotEmpty() }
        val out = mutableListOf<String>()
        var cur = StringBuilder()
        for (s in sentences) {
            // La primera frase va sola, para que la voz empiece cuanto antes.
            if (cur.isNotEmpty() && (out.isEmpty() || cur.length + s.length > max)) { out += cur.toString(); cur = StringBuilder() }
            if (cur.isNotEmpty()) cur.append(' ')
            cur.append(s)
        }
        if (cur.isNotEmpty()) out += cur.toString()
        // Pocas peticiones por respuesta (la voz gratis tiene un límite por minuto).
        return if (out.size <= 3) out else out.take(2) + out.drop(2).joinToString(" ")
    }
}
