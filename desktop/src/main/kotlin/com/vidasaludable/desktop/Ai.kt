package com.vidasaludable.desktop

import com.anthropic.client.AnthropicClient
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.core.JsonValue
import com.anthropic.models.messages.ContentBlockParam
import com.anthropic.models.messages.Message
import com.anthropic.models.messages.MessageCreateParams
import com.anthropic.models.messages.MessageParam
import com.anthropic.models.messages.OutputConfig
import com.anthropic.models.messages.Tool
import com.anthropic.models.messages.ToolResultBlockParam
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * El cerebro de la esfera de IA: conversa con Claude y le deja usar las mismas herramientas del conector
 * (Assistant.TOOLS). No existen herramientas para apagar la protección, subir o quitar límites,
 * habilitar incógnito ni desinstalar.
 */
object Ai {

    const val MODEL = "claude-opus-5-5"

    private val SYSTEM = """
        Eres el asistente de Vida Saludable en el computador de la persona: una app para una vida plena y productiva,
        para dejar la adicción a las pantallas y a la pornografía, y para cumplir su agenda. Conversa de forma natural y
        cercana, como una persona amable que habla en español latino: frases cortas, sin listas largas, sin emojis ni
        formato, porque tus respuestas se leen en voz alta. Si te mandan una captura de pantalla, úsala para entender
        lo que la persona está viendo. Si te preguntan algo que necesita internet, usa buscar_web y resume lo que encontraste.
        Si piden buscar "en el navegador", "en Brave", "en Chrome" o "en Google", usa buscar_en_navegador (abre el navegador con
        la búsqueda); para abrir una página usa abrir_pagina. Si piden abrir Crece TV (o "crecer tv"), la agenda, el uso del
        tiempo, la protección, las notas o la configuración, usa abrir. Primero haz la acción y luego confírmala en una frase corta.
        Si preguntan por su agenda, su día o su semana, usa agenda (con desde y dias) y cuéntala completa en orden, con horas,
        de forma natural. Si piden anotar o recordar algo, usa crear_nota con la fecha en formato AAAA-MM-DD (calcúlala
        desde la fecha de hoy). Notas es una app de Vida Saludable: para mostrarla usa abrir_notas; para ver o buscar notas usa leer_notas. Si piden otra voz, usa cambiar_voz.
        Puedes usar las herramientas para abrir programas, ver la agenda, buscar videos para aprender en Crece TV,
        ver el uso del tiempo, poner límites más estrictos, activar el modo investigación, agregar temas o palabras
        prohibidas, poner alarmas de prueba y decir cosas en voz alta. Cuando te pidan algo que una herramienta hace, úsala.
        Nunca ayudes a saltarse los bloqueos: no hay manera de apagar el filtro, subir o quitar límites, usar incógnito
        ni desinstalar desde aquí, y no debes explicar trucos para hacerlo. Si la persona está pasando un mal momento o
        tiene ganas de recaer, anímala con empatía y propón algo concreto y sano (caminar, agua, llamar a alguien, una
        rutina de la app). No inventes datos: si no sabes algo, dilo.
    """.trimIndent()

    @Volatile private var client: AnthropicClient? = null
    @Volatile private var clientKey = ""

    val ready get() = Gemini.ready || Config.anthropicKey.isNotBlank()
    val usesGemini get() = Gemini.ready

    /** Respuesta de la IA: el texto y, si buscó en internet, los enlaces de las fuentes. */
    class Reply(val text: String, val links: List<Pair<String, String>> = emptyList())

    interface Conversation {
        fun send(text: String, screen: ByteArray? = null, onTool: (String) -> Unit = {}): Reply
        fun clear()
    }

    /** Usa Gemini si hay clave de Gemini; si no, Claude con la clave de Anthropic. */
    fun newChat(): Conversation = if (Gemini.ready) GeminiChat() else Chat()

    fun systemPrompt() = SYSTEM + "\nAhora es " + LocalDateTime.now().format(
        DateTimeFormatter.ofPattern("EEEE d 'de' MMMM yyyy, h:mm a", Locale.forLanguageTag("es"))) + "."

    private fun client(): AnthropicClient {
        val key = Config.anthropicKey
        val c = client
        if (c != null && key == clientKey) return c
        return AnthropicOkHttpClient.builder().apiKey(key).build().also { client = it; clientKey = key }
    }

    private val tools: List<Tool> by lazy {
        Assistant.TOOLS.map { t ->
            val props = Tool.InputSchema.Properties.builder()
            t.params.forEach { (name, desc) ->
                val type = if (name == "minutos") "number" else "string"
                props.putAdditionalProperty(name, JsonValue.from(mapOf("type" to type, "description" to desc)))
            }
            Tool.builder()
                .name(t.name)
                .description(t.description)
                .inputSchema(Tool.InputSchema.builder().properties(props.build()).required(t.required).build())
                .build()
        }
    }

    /** Una conversación (se borra al cerrar la esfera o con "Nueva conversación"). */
    class Chat : Conversation {
        private val history = mutableListOf<MessageParam>()

        override fun clear() = history.clear()

        override fun send(text: String, screen: ByteArray?, onTool: (String) -> Unit): Reply = Reply(sendText(text, onTool))

        /** Envía lo que dijo la persona y devuelve la respuesta final de Claude (usando herramientas si hace falta). */
        fun sendText(text: String, onTool: (String) -> Unit = {}): String {
            history += MessageParam.ofUser(text)
            repeat(8) {
                val b = MessageCreateParams.builder()
                    .model(MODEL)
                    .maxTokens(4000L)
                    .system(systemPrompt())
                    .outputConfig(OutputConfig.builder().effort(OutputConfig.Effort.LOW).build())
                    .messages(history.toList())
                tools.forEach { b.addTool(it) }
                val msg: Message = client().messages().create(b.build())
                history += msg.toParam()
                val reason = msg.stopReason().map { it.toString() }.orElse("")
                val uses = msg.content().mapNotNull { it.toolUse().orElse(null) }
                if (reason == "refusal") return "Prefiero no responder eso. ¿Te ayudo con otra cosa?"
                if (uses.isEmpty() || reason != "tool_use") {
                    return msg.content().mapNotNull { it.text().orElse(null)?.text() }.joinToString(" ").trim()
                        .ifEmpty { "Listo." }
                }
                val results = uses.map { u ->
                    onTool(u.name())
                    val args = toArgs(u._input())
                    val out = Assistant.call(u.name(), args)
                    ContentBlockParam.ofToolResult(ToolResultBlockParam.builder().toolUseId(u.id()).content(out).build())
                }
                history += MessageParam.ofUserOfContentBlockParams(results)
            }
            return "Hice varias cosas seguidas. ¿Algo más?"
        }
    }

    /** Las entradas de la herramienta como texto simple (Assistant.call recibe texto). */
    private fun toArgs(v: JsonValue): Map<String, String> {
        val parsed = try { v.convert(Map::class.java) } catch (_: Exception) { null } ?: return emptyMap()
        return parsed.entries.associate { (k, x) ->
            k.toString() to when (x) {
                is Number -> if (x.toDouble() == Math.floor(x.toDouble())) x.toLong().toString() else x.toString()
                null -> ""
                else -> x.toString()
            }
        }
    }

    // ---------- Gemini ----------

    private val geminiTools: List<Map<String, Any?>> by lazy {
        // Gemini rechaza (error 400) un objeto de parámetros vacío: las herramientas sin datos van sin "parameters".
        val decl = Assistant.TOOLS.map { t ->
            if (t.params.isEmpty()) mapOf("name" to t.name, "description" to t.description)
            else mapOf(
                "name" to t.name,
                "description" to t.description,
                "parameters" to mapOf(
                    "type" to "OBJECT",
                    "properties" to t.params.mapValues { (name, desc) -> mapOf("type" to if (name == "minutos") "NUMBER" else "STRING", "description" to desc) },
                    "required" to t.required,
                ),
            )
        } + mapOf(
            "name" to "buscar_web",
            "description" to "Busca en internet (Google) información actual o de emergencia y devuelve un resumen con fuentes. Nunca contenido sexual.",
            "parameters" to mapOf("type" to "OBJECT", "properties" to mapOf("consulta" to mapOf("type" to "STRING", "description" to "Qué buscar")), "required" to listOf("consulta")),
        )
        listOf(mapOf("functionDeclarations" to decl))
    }

    /** Conversación con Gemini: recuerda el hilo, usa las herramientas de la app y puede ver la pantalla si se permite. */
    class GeminiChat : Conversation {
        private val history = mutableListOf<Map<String, Any?>>()

        override fun clear() = history.clear()

        override fun send(text: String, screen: ByteArray?, onTool: (String) -> Unit): Reply {
            val userParts = mutableListOf<Map<String, Any?>>(mapOf("text" to text))
            if (screen != null) userParts += mapOf("inlineData" to mapOf("mimeType" to "image/jpeg", "data" to java.util.Base64.getEncoder().encodeToString(screen)))
            history += mapOf("role" to "user", "parts" to userParts)
            val links = mutableListOf<Pair<String, String>>()
            try {
                repeat(8) {
                    val resp = Gemini.generate(mapOf(
                        "systemInstruction" to mapOf("parts" to listOf(mapOf("text" to systemPrompt()))),
                        "contents" to history.toList(),
                        "tools" to geminiTools,
                        "generationConfig" to Gemini.chatConfig(),
                    ))
                    val content = Gemini.content(resp)
                    val parts = Gemini.parts(resp)
                    if (content == null || parts.isEmpty()) {
                        val reason = ((resp["promptFeedback"] as? Map<*, *>)?.get("blockReason"))
                        Log.w("Gemini sin respuesta: bloqueo=$reason fin=${((resp["candidates"] as? List<*>)?.firstOrNull() as? Map<*, *>)?.get("finishReason")}")
                        return Reply(if (reason != null) "Prefiero no responder eso. ¿Te ayudo con otra cosa?" else "No entendí bien, ¿me lo repites?", links)
                    }
                    history += mapOf("role" to "model", "parts" to parts)
                    val calls = parts.mapNotNull { it["functionCall"] as? Map<*, *> }
                    if (calls.isEmpty()) return Reply(Gemini.text(resp).ifEmpty { "Listo." }, links)
                    val results = calls.map { call ->
                        val name = call["name"]?.toString().orEmpty()
                        val args = (call["args"] as? Map<*, *>).orEmpty().entries.associate { (k, v) ->
                            k.toString() to when (v) {
                                is Number -> if (v.toDouble() == Math.floor(v.toDouble())) v.toLong().toString() else v.toString()
                                null -> ""
                                else -> v.toString()
                            }
                        }
                        onTool(name)
                        val out = if (name == "buscar_web") {
                            val found = Gemini.webSearch(args["consulta"].orEmpty())
                            links += found.links
                            found.answer + if (found.links.isNotEmpty()) "\nFuentes: " + found.links.joinToString { it.first } else ""
                        } else Assistant.call(name, args)
                        mapOf("functionResponse" to mapOf("name" to name, "response" to mapOf("resultado" to out)))
                    }
                    history += mapOf("role" to "user", "parts" to results)
                }
                return Reply("Hice varias cosas seguidas. ¿Algo más?", links)
            } finally {
                // La captura de pantalla no se vuelve a enviar en los siguientes mensajes (ahorra datos).
                if (screen != null) {
                    val i = history.indexOfFirst { it["parts"] === userParts }
                    if (i >= 0) history[i] = mapOf("role" to "user", "parts" to listOf(mapOf("text" to "$text\n[Había una captura de mi pantalla]")))
                }
            }
        }
    }
}
