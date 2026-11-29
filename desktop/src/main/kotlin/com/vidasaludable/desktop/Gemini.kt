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
    /** Respaldo si el modelo elegido no existe o está saturado: otros Flash y los Flash-Lite (casi nunca saturados). */
    private val FALLBACK_MODELS = listOf("gemini-2.5-flash", "gemini-flash-latest", "gemini-2.5-flash-lite", "gemini-flash-lite-latest", "gemini-2.0-flash", "gemini-2.0-flash-lite")

    /** Google está saturado o hubo un fallo pasajero: vale la pena reintentar u otro modelo. */
    fun busy(e: Throwable) = (e as? ApiError)?.code in setOf(429, 500, 502, 503, 504) ||
        e is java.net.SocketTimeoutException || e.message.orEmpty().contains("overloaded", true) || e.message.orEmpty().contains("high demand", true)
    private const val TTS_MODEL = "gemini-2.5-flash-preview-tts"

    val ready get() = Config.geminiKey.isNotBlank()

    class ApiError(val code: Int, msg: String) : Exception(msg)

    /**
     * Deja el asistente listo con una clave nueva: comprueba que sirve, mira qué modelos permite la clave,
     * elige el mejor para conversar, activa la voz natural si está disponible y muestra la esfera.
     * La clave solo se guarda (cifrada) si funciona. Devuelve un mensaje para la persona.
     */
    fun setup(key: String): String {
        val c = URI("https://generativelanguage.googleapis.com/v1beta/models?pageSize=200").toURL().openConnection() as HttpURLConnection
        c.connectTimeout = 15000; c.readTimeout = 20000
        c.setRequestProperty("x-goog-api-key", key)
        val code = c.responseCode
        val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        if (code !in 200..299) {
            val msg = ((Json.parse(text) as? Map<*, *>)?.get("error") as? Map<*, *>)?.get("message")?.toString() ?: "HTTP $code"
            return if (code == 400 || code == 403) "Esa clave no funciona (Google dice: $msg). Revisa que la copiaste completa." else "No pude comprobar la clave: $msg"
        }
        val names = ((Json.parse(text) as? Map<*, *>)?.get("models") as? List<*>).orEmpty()
            .mapNotNull { (it as? Map<*, *>)?.get("name")?.toString()?.removePrefix("models/") }.toSet()
        val chat = (listOf(Config.geminiModel) + FALLBACK_MODELS).firstOrNull { it in names }
            ?: names.filter { it.startsWith("gemini") && it.contains("flash") && !it.contains("tts") && !it.contains("image") && !it.contains("live") }.maxOrNull()
            ?: FALLBACK_MODELS.first()
        val oldKey = Config.geminiKey; val oldModel = Config.geminiModel
        Config.geminiKey = key
        Config.geminiModel = chat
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
        Log.w("prueba de Gemini con $chat: ${hello.take(40)}")
        val voice = TTS_MODEL in names
        Config.aiNaturalVoice = voice
        Config.showOrb = true
        AiOrb.show()
        AiOrb.keyChanged()
        return "¡Asistente listo y probado! Usa $chat" + (if (voice) " con voz natural" else "") +
            ". Puedes escribirle o hablarle desde la esfera abajo a la derecha, buscar en internet y, si lo activas, que vea tu pantalla."
    }

    /**
     * Ajustes de conversación: respuestas cortas y rápidas. En los modelos 2.5 Flash se apaga el "pensamiento"
     * (si no, tarda mucho y gasta la respuesta pensando).
     */
    fun chatConfig(): Map<String, Any?> = mapOf("temperature" to 0.8, "maxOutputTokens" to 2048)

    /** En 2.5 Flash apaga el pensamiento (en otros modelos no se toca, porque no todos lo aceptan). */
    private fun tuned(body: Map<String, Any?>, model: String): Map<String, Any?> {
        if (!model.startsWith("gemini-2.5-flash")) return body
        val cfg = (body["generationConfig"] as? Map<*, *>)?.entries?.associate { it.key.toString() to it.value }.orEmpty()
        return body + ("generationConfig" to cfg + ("thinkingConfig" to mapOf("thinkingBudget" to 0)))
    }

    /** Explica un error de Gemini en palabras simples, con lo que dijo Google. */
    fun explain(e: Throwable): String {
        val code = (e as? ApiError)?.code ?: 0
        val m = e.message.orEmpty()
        return when {
            code == 400 && m.contains("API key", true) -> "La clave de Gemini no sirve. Revísala y pégala de nuevo."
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

    /** POST a un modelo; si el modelo elegido ya no existe (404), prueba los de respaldo. */
    fun generate(body: Map<String, Any?>, model: String = Config.geminiModel): Map<*, *> {
        val models = (listOf(model) + FALLBACK_MODELS).distinct()
        var last: Exception? = null
        // Dos vueltas: si todos los modelos están saturados, se espera un poco y se intenta otra vez.
        for (round in 0 until 2) {
            for (m in models) {
                // Con el modelo principal, un reintento corto antes de pasar al siguiente.
                for (attempt in 0 until (if (m == model) 2 else 1)) {
                    try {
                        return post(m, tuned(body, m))
                    } catch (e: Exception) {
                        last = e
                        val code = (e as? ApiError)?.code ?: 0
                        if (code == 404 || (code == 400 && e.message.orEmpty().contains("model", true) && !e.message.orEmpty().contains("API key", true))) break
                        if (!busy(e)) throw e
                        Log.w("Gemini $m ocupado ($code): ${e.message?.take(80)}")
                        if (attempt == 0 && m == model) Thread.sleep(1500)
                    }
                }
            }
            if (round == 0) Thread.sleep(4000)
        }
        throw last ?: ApiError(0, "sin modelo")
    }

    fun post(model: String, body: Map<String, Any?>): Map<*, *> {
        val c = URI("$BASE$model:generateContent").toURL().openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.doOutput = true
        c.connectTimeout = 15000; c.readTimeout = 45000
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
        ))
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
        ))
        return text(resp).trim().let { if (it == "-" || it.length < 2) "" else it }
    }

    /** Voz natural: devuelve audio PCM de 16 bits a 24 kHz, o null si no está disponible. */
    fun speech(text: String, voice: String = "Kore"): ByteArray? = try {
        val resp = post(TTS_MODEL, mapOf(
            "contents" to listOf(mapOf("parts" to listOf(mapOf("text" to "Di con voz cálida y natural, en español: $text")))),
            "generationConfig" to mapOf(
                "responseModalities" to listOf("AUDIO"),
                "speechConfig" to mapOf("voiceConfig" to mapOf("prebuiltVoiceConfig" to mapOf("voiceName" to voice))),
            ),
        ))
        val data = parts(resp).firstNotNullOfOrNull { (it["inlineData"] as? Map<*, *>)?.get("data") as? String }
        data?.let { Base64.getDecoder().decode(it) }
    } catch (e: Exception) {
        Log.w("voz de Gemini: ${e.message}"); null
    }
}
