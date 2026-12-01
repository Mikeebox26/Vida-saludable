package com.vidasaludable.desktop

import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Lo que Claude puede hacer dentro de la app (por el conector MCP). Corre en la copia abierta de la app.
 * A propósito NO hay herramientas para apagar la protección, quitar o subir límites, habilitar incógnito
 * ni desinstalar: eso solo se hace a mano con el PIN.
 */
object Assistant {

    class Tool(val name: String, val description: String, val params: Map<String, String> = emptyMap(), val required: List<String> = emptyList())

    val TOOLS = listOf(
        Tool("estado", "Estado de Vida Saludable: protección, modo investigación, versión y uso de hoy."),
        Tool("listar_programas", "Lista los programas que se pueden abrir en este computador."),
        Tool("abrir_programa", "Abre un programa por su nombre (por ejemplo Chrome, Blender, WhatsApp). En modo investigación los programas bloqueados no abren.",
            mapOf("nombre" to "Nombre del programa"), listOf("nombre")),
        Tool("agenda", "Próximos asuntos de la agenda (Google Calendar) con fecha y hora."),
        Tool("crece_buscar", "Abre Crece TV (videos para aprender, sin Shorts ni contenido sexual) y busca un tema.",
            mapOf("tema" to "Qué buscar"), listOf("tema")),
        Tool("abrir", "Abre una parte de Vida Saludable: 'crece' (Crece TV, videos para aprender), 'escritorio', 'programas' " +
            "(todos los programas), 'proteccion' (filtros), 'uso' (uso del tiempo), 'agenda', 'configuracion' o 'ajustes'.",
            mapOf("que" to "crece | escritorio | programas | proteccion | uso | agenda | configuracion | ajustes"), listOf("que")),
        Tool("buscar_en_navegador", "Abre el navegador (Brave, Chrome o Edge) con una búsqueda de Google con SafeSearch, para que la persona vea " +
            "los resultados. Úsala cuando pida buscar algo 'en el navegador', 'en Brave', 'en Chrome' o 'en Google'. Nunca contenido sexual.",
            mapOf("consulta" to "Qué buscar", "navegador" to "brave | chrome | edge, o vacío para el predeterminado"), listOf("consulta")),
        Tool("abrir_pagina", "Abre una página web en el navegador (Brave, Chrome o Edge). Las páginas bloqueadas no se abren.",
            mapOf("url" to "Dirección de la página", "navegador" to "brave | chrome | edge, o vacío para el predeterminado"), listOf("url")),
        Tool("uso_del_tiempo", "Tiempo de uso de hoy por programa y sus límites diarios."),
        Tool("poner_limite", "Pone o BAJA el límite diario de un programa (subirlo o quitarlo pide el PIN y no se puede desde aquí).",
            mapOf("programa" to "Nombre del programa, p. ej. discord", "minutos" to "Minutos al día"), listOf("programa", "minutos")),
        Tool("modo_investigacion", "Activa el modo investigación hasta la medianoche (no se puede deshacer)."),
        Tool("agregar_tema", "Agrega un tema a 'Mis temas' de Crece TV (se guarda con la cuenta de Google).",
            mapOf("tema" to "Tema"), listOf("tema")),
        Tool("agregar_palabra_prohibida", "Agrega una palabra prohibida a los filtros (quitar pide el PIN).",
            mapOf("palabra" to "Palabra"), listOf("palabra")),
        Tool("decir", "Dice un texto en voz alta por los parlantes del computador.", mapOf("texto" to "Texto"), listOf("texto")),
        Tool("alarma_prueba", "Muestra la alarma a pantalla completa con un asunto, como recordatorio inmediato.",
            mapOf("asunto" to "Texto del recordatorio"), listOf("asunto")),
    )

    private val es = Locale.forLanguageTag("es")

    fun call(name: String, args: Map<String, String>): String = try {
        when (name) {
            "estado" -> {
                val usage = Config.usageToday().entries.sortedByDescending { it.value }.take(5)
                "Protección: ${if (Config.protectionOn) "encendida" else "apagada"}. " +
                    "Modo investigación: ${if (Config.researchMode) "activo hasta la medianoche" else "apagado"}. " +
                    "Versión ${Updater.current}. Más usado hoy: " +
                    (usage.joinToString { "${it.key.removeSuffix(".exe")} ${it.value / 60} min" }.ifEmpty { "nada todavía" })
            }
            "listar_programas" -> {
                if (Apps.list.isEmpty()) Apps.load()
                (Apps.desktop.map { it.name } + Apps.list.map { it.name }).distinct().joinToString("\n")
            }
            "abrir_programa" -> openProgram(args["nombre"].orEmpty())
            "agenda" -> {
                val z = ZoneId.systemDefault()
                val f = DateTimeFormatter.ofPattern("EEEE d 'de' MMMM, h:mm a", es)
                if (!Google.calendarReady && Config.icsUrl.isBlank()) "La agenda todavía no está conectada: se conecta al iniciar sesión con Google."
                else Agenda.upcoming.take(15).joinToString("\n") { "${f.format(it.begin.atZone(z))}: ${it.title}" }
                    .ifEmpty { "No hay asuntos en los próximos 7 días." }
            }
            "crece_buscar" -> {
                if (Config.researchMode && Config.protectionOn) "Crece TV está bloqueado en modo investigación."
                else { CreceWindow.open(args["tema"].orEmpty()); "Abrí Crece TV buscando “${args["tema"]}”." }
            }
            "abrir" -> openPart(args["que"].orEmpty())
            "buscar_en_navegador" -> Browser.search(args["consulta"].orEmpty(), args["navegador"].orEmpty())
            "abrir_pagina" -> Browser.openPage(args["url"].orEmpty(), args["navegador"].orEmpty())
            "uso_del_tiempo" -> {
                val limits = Config.limits
                val usage = Config.usageToday()
                (usage.keys + limits.keys).distinct().sortedByDescending { usage[it] ?: 0 }.joinToString("\n") {
                    "${it.removeSuffix(".exe")}: ${(usage[it] ?: 0) / 60} min hoy" + (limits[it]?.let { l -> ", límite $l min" } ?: "")
                }.ifEmpty { "Todavía no hay uso registrado hoy." }
            }
            "poner_limite" -> {
                val raw = args["programa"].orEmpty().trim().lowercase()
                val exe = if (raw.endsWith(".exe")) raw else "$raw.exe"
                val min = args["minutos"]?.toDoubleOrNull()?.toInt() ?: return "Los minutos deben ser un número."
                val current = Config.limits[exe]
                when {
                    raw.isEmpty() || min < 0 -> "Datos inválidos."
                    current != null && min > current -> "Subir el límite de ${raw} pide el PIN: hazlo a mano en Vida Saludable > Uso del tiempo."
                    else -> { Config.limits = Config.limits + (exe to min); "Listo: ${raw.removeSuffix(".exe")} tiene límite de $min minutos al día." }
                }
            }
            "modo_investigacion" -> { Config.startResearch("Claude"); "Modo investigación activo hasta la medianoche." }
            "agregar_tema" -> { Config.wantTopics = Config.wantTopics + args["tema"].orEmpty().trim(); "Tema agregado." }
            "agregar_palabra_prohibida" -> {
                val w = args["palabra"].orEmpty().trim().lowercase()
                if (w.isEmpty()) "Falta la palabra." else { Config.keywords = (Config.keywords + w).distinct(); "Palabra agregada al filtro." }
            }
            "decir" -> { Voice.say(args["texto"].orEmpty()); "Lo dije en voz alta." }
            "alarma_prueba" -> {
                val now = java.time.Instant.now()
                AlarmWindow.open(Ics.Event("claude-${now.epochSecond}", args["asunto"].orEmpty().ifEmpty { "Recordatorio" }, "", "Recordatorio de Claude", now, now.plusSeconds(1800)))
                "Mostré la alarma."
            }
            else -> "No conozco la herramienta $name."
        }
    } catch (e: Exception) {
        Log.w("asistente $name: ${e.message}")
        "No se pudo: ${e.message}"
    }

    /** Abre una parte de la app; entiende nombres sueltos ("crecer tv", "filtros", "límites"...). */
    private fun openPart(raw: String): String {
        val q = java.text.Normalizer.normalize(raw.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").trim()
        fun section(key: String, name: String) = UiHooks.openSection?.let { it(key); "Abrí $name en Vida Saludable." }
            ?: run { UiHooks.openSettings?.invoke(); "Abrí Vida Saludable." }
        return when {
            q.contains("crece") || q.contains("video") || q.contains("youtube") || q.contains("tv") ->
                if (Config.researchMode && Config.protectionOn) "Crece TV está bloqueado en modo investigación."
                else { CreceWindow.open(); "Abrí Crece TV." }
            q.contains("escritorio") || q.contains("inicio") -> { UiHooks.showDesktop?.invoke(); "Mostré el escritorio Vida Saludable." }
            q.contains("programa") || q.contains("apps") || q.contains("aplicacion") -> { AllPrograms.open(); "Abrí Todos los programas." }
            q.contains("protec") || q.contains("filtro") || q.contains("palabra") || q.contains("sitio") -> section("proteccion", "Protección")
            q.contains("uso") || q.contains("tiempo") || q.contains("limite") -> section("uso", "Uso del tiempo")
            q.contains("agenda") || q.contains("calendario") -> section("agenda", "la Agenda")
            q.contains("config") || q.contains("cuenta") || q.contains("tema") || q.contains("color") -> section("cuenta", "Configuración")
            q.contains("ajuste") || q.contains("vida saludable") || q.isEmpty() -> { UiHooks.openSettings?.invoke(); "Abrí Vida Saludable." }
            else -> "Puedo abrir: Crece TV, escritorio, programas, protección, uso del tiempo, agenda o configuración."
        }
    }

    private fun openProgram(name: String): String {
        val q = name.trim().lowercase()
        if (q.isEmpty()) return "Falta el nombre del programa."
        if (q.contains("youtube") || q.contains("crece")) { CreceWindow.open(); return "Abrí Crece TV (en lugar de YouTube)." }
        if (Apps.list.isEmpty()) Apps.load()
        val desk = Apps.desktop.firstOrNull { it.name.lowercase() == q } ?: Apps.desktop.firstOrNull { it.name.lowercase().contains(q) }
        if (desk != null) {
            if (Apps.blocked(desk)) return "${desk.name} está bloqueado: modo investigación hasta la medianoche."
            Apps.open(desk); return "Abrí ${desk.name}."
        }
        val app = Apps.list.firstOrNull { it.name.lowercase() == q } ?: Apps.list.firstOrNull { it.name.lowercase().contains(q) }
            ?: return "No encontré un programa llamado “$name”."
        if (Apps.blocked(app)) return "${app.name} está bloqueado: modo investigación hasta la medianoche."
        Apps.open(app)
        return "Abrí ${app.name}."
    }
}

/** Accesos que pone la interfaz para que el asistente pueda abrir ventanas. */
object UiHooks {
    @Volatile var openSettings: (() -> Unit)? = null
    @Volatile var showDesktop: (() -> Unit)? = null
    /** Abre la ventana principal en una sección: inicio, proteccion, uso, agenda o cuenta. */
    @Volatile var openSection: ((String) -> Unit)? = null
}
