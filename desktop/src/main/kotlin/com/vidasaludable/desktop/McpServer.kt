package com.vidasaludable.desktop

import java.io.PrintStream
import java.net.InetAddress
import java.net.Socket
import java.util.Base64

/**
 * Conector MCP para Claude de escritorio (`VidaSaludable-Claude.exe`, por stdio). Recibe las órdenes de Claude
 * y se las pasa a la copia abierta de Vida Saludable por 127.0.0.1, que es la que tiene los permisos.
 */
object McpServer {

    const val PORT = 47623

    fun run() {
        val out = PrintStream(System.out, true, "UTF-8")
        val input = System.`in`.bufferedReader(Charsets.UTF_8)
        while (true) {
            val line = input.readLine() ?: break
            if (line.isBlank()) continue
            val msg = try { Json.parse(line) as? Map<*, *> } catch (_: Exception) { null } ?: continue
            val id = msg["id"]
            val method = msg["method"] as? String ?: continue
            if (id == null) continue // notificaciones: no se responden
            val result: Any? = when (method) {
                "initialize" -> mapOf(
                    "protocolVersion" to ((msg["params"] as? Map<*, *>)?.get("protocolVersion") ?: "2024-11-05"),
                    "capabilities" to mapOf("tools" to emptyMap<String, Any>()),
                    "serverInfo" to mapOf("name" to "vida-saludable", "version" to Updater.current),
                    "instructions" to "Herramientas de Vida Saludable (Windows). Responde en español. No existen herramientas para " +
                        "apagar la protección, quitar o subir límites, habilitar incógnito ni desinstalar: eso pide el PIN a mano.",
                )
                "ping" -> emptyMap<String, Any>()
                "tools/list" -> mapOf("tools" to Assistant.TOOLS.map { t ->
                    mapOf(
                        "name" to t.name, "description" to t.description,
                        "inputSchema" to mapOf(
                            "type" to "object",
                            "properties" to t.params.mapValues { (k, d) -> mapOf("type" to if (k == "minutos") "number" else "string", "description" to d) },
                            "required" to t.required,
                        ),
                    )
                })
                "tools/call" -> {
                    val p = msg["params"] as? Map<*, *> ?: emptyMap<String, Any>()
                    val name = p["name"]?.toString().orEmpty()
                    val args = (p["arguments"] as? Map<*, *>)?.entries?.associate { it.key.toString() to formatArg(it.value) } ?: emptyMap()
                    val text = forward(name, args)
                    mapOf("content" to listOf(mapOf("type" to "text", "text" to text)))
                }
                else -> null
            }
            val resp = if (result != null) mapOf("jsonrpc" to "2.0", "id" to id, "result" to result)
            else mapOf("jsonrpc" to "2.0", "id" to id, "error" to mapOf("code" to -32601, "message" to "Método no soportado: $method"))
            out.println(Json.write(resp))
        }
    }

    private fun formatArg(v: Any?): String = when (v) {
        is Double -> if (v % 1.0 == 0.0) v.toLong().toString() else v.toString()
        null -> ""
        else -> v.toString()
    }

    /** Envía la orden a la app abierta: "tool <nombre> <json en base64>". */
    private fun forward(name: String, args: Map<String, String>): String = try {
        Socket(InetAddress.getLoopbackAddress(), PORT).use { s ->
            s.soTimeout = 60_000
            val payload = Base64.getEncoder().encodeToString(Json.write(args).toByteArray(Charsets.UTF_8))
            s.getOutputStream().write("tool $name $payload\n".toByteArray(Charsets.UTF_8))
            s.getOutputStream().flush()
            val line = s.getInputStream().bufferedReader(Charsets.UTF_8).readLine() ?: ""
            String(Base64.getDecoder().decode(line), Charsets.UTF_8)
        }
    } catch (e: Exception) {
        "Vida Saludable no está abierta en este computador (${e.message}). Ábrela y vuelve a intentarlo."
    }

    /** Lo usa la app abierta para responder una orden recibida por el puerto. */
    fun handle(line: String): String {
        val parts = line.split(' ', limit = 3)
        val args = (Json.parse(String(Base64.getDecoder().decode(parts.getOrElse(2) { "" }), Charsets.UTF_8)) as? Map<*, *>)
            ?.entries?.associate { it.key.toString() to (it.value?.toString() ?: "") } ?: emptyMap()
        val text = Assistant.call(parts.getOrElse(1) { "" }, args)
        return Base64.getEncoder().encodeToString(text.toByteArray(Charsets.UTF_8))
    }

    // ---------- Conectar con Claude de escritorio ----------

    /** Agrega este conector a la configuración de Claude de escritorio. Devuelve un mensaje para el usuario. */
    fun connectClaudeDesktop(): String {
        val appData = System.getenv("APPDATA") ?: return "No encontré la carpeta de Claude."
        val dir = java.io.File(appData, "Claude")
        dir.mkdirs()
        val file = java.io.File(dir, "claude_desktop_config.json")
        val exe = Win.exePath()?.let { java.io.File(java.io.File(it).parentFile, "VidaSaludable-Claude.exe").absolutePath }
            ?: return "Este conector solo funciona con la app instalada."
        @Suppress("UNCHECKED_CAST")
        val root = (if (file.exists()) runCatching { Json.parse(file.readText()) as? Map<String, Any?> }.getOrNull() else null)
            ?.toMutableMap() ?: mutableMapOf()
        if (file.exists() && root.isEmpty() && file.readText().isNotBlank()) return "No pude leer la configuración de Claude; no la toqué."
        @Suppress("UNCHECKED_CAST")
        val servers = ((root["mcpServers"] as? Map<String, Any?>) ?: emptyMap()).toMutableMap()
        servers["vida-saludable"] = mapOf("command" to exe, "args" to emptyList<String>())
        root["mcpServers"] = servers
        if (file.exists()) file.copyTo(java.io.File(dir, "claude_desktop_config.respaldo.json"), overwrite = true)
        file.writeText(Json.write(root))
        return "Listo. Cierra Claude de escritorio por completo (también junto al reloj) y ábrelo otra vez: verás las herramientas de Vida Saludable."
    }
}
