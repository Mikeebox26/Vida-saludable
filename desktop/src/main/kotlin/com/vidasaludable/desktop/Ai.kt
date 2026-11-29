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
        Eres el asistente de Vida Saludable en el computador de la persona: una app para dejar la adicción a las pantallas
        y a la pornografía, y para cumplir su agenda. Hablas en español, con frases cortas y cálidas, porque tus respuestas
        se leen en voz alta: responde en 1 a 3 frases, sin listas largas, sin emojis ni formato.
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

    val ready get() = Config.anthropicKey.isNotBlank()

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
    class Chat {
        private val history = mutableListOf<MessageParam>()

        fun clear() = history.clear()

        /** Envía lo que dijo la persona y devuelve la respuesta final de Claude (usando herramientas si hace falta). */
        fun send(text: String, onTool: (String) -> Unit = {}): String {
            history += MessageParam.builder().role(MessageParam.Role.USER).content(text).build()
            repeat(8) {
                val b = MessageCreateParams.builder()
                    .model(MODEL)
                    .maxTokens(4000L)
                    .system(SYSTEM + "\nAhora es " + LocalDateTime.now().format(DateTimeFormatter.ofPattern("EEEE d 'de' MMMM yyyy, h:mm a", Locale.forLanguageTag("es"))) + ".")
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
        val parsed = Json.parse(com.anthropic.core.ObjectMappers.jsonMapper().writeValueAsString(v)) as? Map<*, *> ?: return emptyMap()
        return parsed.entries.associate { (k, x) ->
            k.toString() to when (x) {
                is Number -> if (x.toDouble() == Math.floor(x.toDouble())) x.toLong().toString() else x.toString()
                null -> ""
                else -> x.toString()
            }
        }
    }
}
