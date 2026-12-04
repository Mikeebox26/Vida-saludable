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
        Tool("agenda", "Lee la agenda completa de Google Calendar (eventos con hora de inicio y fin, lugar y detalles) y las notas " +
            "de esos días. Sin datos: hoy y los próximos 7 días. Úsala cuando pregunten por su agenda, su día, su semana o una fecha.",
            mapOf("desde" to "Fecha de inicio: hoy, mañana, el viernes o AAAA-MM-DD (vacío = hoy)", "dias" to "Cuántos días leer, de 1 a 60 (vacío = 7)")),
        Tool("crear_nota", "Guarda una nota en un día (y a una hora si la dicen): ideas, tareas, recordatorios, compras.",
            mapOf("texto" to "La nota, clara y corta", "fecha" to "hoy, mañana, el lunes o AAAA-MM-DD (vacío = hoy)", "hora" to "Hora opcional, p. ej. 15:30",
                "mostrar" to "si para abrir la app Notas en ese día (vacío = no)"),
            listOf("texto")),
        Tool("abrir_notas", "Abre la app Notas de Vida Saludable en un día, para que la persona vea y edite sus notas.",
            mapOf("fecha" to "hoy, mañana, el viernes o AAAA-MM-DD (vacío = hoy)")),
        Tool("leer_notas", "Lee las notas de un día o de varios días, o busca una palabra en todas las notas.",
            mapOf("fecha" to "hoy, mañana, AAAA-MM-DD o 'todas' (vacío = hoy)", "dias" to "Cuántos días desde la fecha (vacío = 1)", "buscar" to "Palabra a buscar (opcional)")),
        Tool("marcar_nota", "Marca una nota como hecha (o pendiente otra vez) por su número (#).",
            mapOf("numero" to "Número de la nota", "hecha" to "si o no (vacío = si)"), listOf("numero")),
        Tool("borrar_nota", "Borra una nota por su número (#).", mapOf("numero" to "Número de la nota"), listOf("numero")),
        Tool("cambiar_voz", "Cambia la voz con la que habla el asistente: Kore (mujer, firme), Aoede (mujer, suave), " +
            "Puck (hombre, alegre) o Charon (hombre, grave).", mapOf("voz" to "Kore | Aoede | Puck | Charon"), listOf("voz")),
        Tool("crece_buscar", "Abre Crece TV (videos para aprender, sin Shorts ni contenido sexual) y busca un tema.",
            mapOf("tema" to "Qué buscar"), listOf("tema")),
        Tool("abrir", "Abre una app o parte de Vida Saludable: 'crece' (app Crece TV, videos para aprender), 'notas' (app Notas), 'escritorio', 'programas' " +
            "(todos los programas), 'proteccion' (filtros), 'uso' (uso del tiempo), 'agenda', 'notas', 'configuracion' o 'ajustes'.",
            mapOf("que" to "crece | escritorio | programas | proteccion | uso | agenda | notas | configuracion | ajustes"), listOf("que")),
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
            "agenda" -> agenda(args["desde"].orEmpty(), args["dias"]?.toDoubleOrNull()?.toInt() ?: 7)
            "crear_nota" -> {
                val text = args["texto"].orEmpty().trim()
                val date = Notes.parseDate(args["fecha"].orEmpty())
                when {
                    text.isEmpty() -> "Falta el texto de la nota."
                    date == null -> "No entendí la fecha “${args["fecha"]}”. Usa AAAA-MM-DD."
                    else -> {
                        val n = Notes.add(text, date, args["hora"].orEmpty())
                        if (args["mostrar"].orEmpty().lowercase().startsWith("s")) NotesWindow.open(date)
                        "Nota #${n.id} guardada en la app Notas para ${Notes.dayName(date)}."
                    }
                }
            }
            "abrir_notas" -> {
                val d = Notes.parseDate(args["fecha"].orEmpty()) ?: return "No entendí la fecha “${args["fecha"]}”."
                NotesWindow.open(d); "Abrí la app Notas en ${Notes.dayName(d)}."
            }
            "leer_notas" -> {
                val f = args["fecha"].orEmpty().trim()
                val q = args["buscar"].orEmpty().trim()
                if (f.equals("todas", true) || (f.isEmpty() && q.isNotEmpty())) {
                    if (q.isNotEmpty()) Notes.search(q)
                    else Notes.all().takeLast(40).joinToString("\n") { "${Notes.dayName(it.date)}: ${Notes.line(it)}" }.ifEmpty { "No hay notas todavía." }
                } else {
                    val date = Notes.parseDate(f) ?: return "No entendí la fecha “$f”."
                    Notes.describe(date, (args["dias"]?.toDoubleOrNull()?.toInt() ?: 1).coerceIn(1, 60), q)
                }
            }
            "marcar_nota" -> {
                val id = args["numero"].orEmpty().filter { it.isDigit() }.toIntOrNull() ?: return "Falta el número de la nota."
                val done = !args["hecha"].orEmpty().trim().lowercase().startsWith("n")
                if (Notes.setDone(id, done)) "Nota #$id marcada como ${if (done) "hecha" else "pendiente"}." else "No hay una nota #$id."
            }
            "borrar_nota" -> {
                val id = args["numero"].orEmpty().filter { it.isDigit() }.toIntOrNull() ?: return "Falta el número de la nota."
                if (Notes.remove(id)) "Borré la nota #$id." else "No hay una nota #$id."
            }
            "cambiar_voz" -> {
                val v = Gemini.voiceFor(args["voz"].orEmpty())
                if (v == null) "Las voces son: " + Gemini.VOICES.joinToString("; ") { it.second } + "."
                else { Config.aiVoice = v; UiHooks.voiceChanged?.invoke(); "Listo, ahora hablo con la voz $v." +
                    if (!Ai.usesGemini) " (Las voces naturales funcionan con Gemini; con Claude se usa la voz de Windows.)" else "" }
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

    /** Agenda completa de varios días: eventos (hora de inicio y fin, lugar, detalles) y las notas de cada día. */
    private fun agenda(fromRaw: String, daysRaw: Int): String {
        val days = daysRaw.coerceIn(1, 60)
        val from = Notes.parseDate(fromRaw) ?: return "No entendí la fecha “$fromRaw”. Usa AAAA-MM-DD."
        val z = ZoneId.systemDefault()
        val connected = Google.calendarReady || Config.icsUrl.isNotBlank()
        val events = if (!connected) emptyList() else try {
            Agenda.between(from.atStartOfDay(z).toInstant(), from.plusDays(days.toLong()).atStartOfDay(z).toInstant())
        } catch (e: Exception) { return "No pude leer el calendario: ${e.message}" }
        val hour = DateTimeFormatter.ofPattern("h:mm a", es)
        val out = StringBuilder()
        if (!connected) out.append("El calendario todavía no está conectado: se conecta al iniciar sesión con Google en Vida Saludable.\n")
        for (i in 0 until days) {
            val d = from.plusDays(i.toLong())
            val start = d.atStartOfDay(z).toInstant(); val end = d.plusDays(1).atStartOfDay(z).toInstant()
            val ev = events.filter { it.begin < end && it.end > start }
            val notes = Notes.of(d)
            if (ev.isEmpty() && notes.isEmpty() && days > 1) continue
            out.append(Notes.dayName(d).replaceFirstChar { it.uppercase() }).append(":\n")
            if (ev.isEmpty()) out.append("  Sin eventos en el calendario.\n")
            for (e in ev) {
                val allDay = java.time.Duration.between(e.begin, e.end).toHours() >= 23
                out.append("  ").append(if (allDay) "Todo el día" else "${hour.format(e.begin.atZone(z))} a ${hour.format(e.end.atZone(z))}")
                    .append(": ").append(e.title)
                if (e.location.isNotBlank()) out.append(" (en ${e.location.trim()})")
                if (e.description.isNotBlank()) out.append(". Detalles: ").append(e.description.replace(Regex("<[^>]+>|\\s+"), " ").trim().take(160))
                out.append("\n")
            }
            if (notes.isNotEmpty()) out.append("  Notas: ").append(notes.joinToString("; ") { Notes.line(it) }).append("\n")
        }
        return out.toString().trim().ifEmpty { "No hay eventos ni notas en esos días." }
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
            q.contains("nota") -> { NotesWindow.open(); "Abrí la app Notas." }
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
    /** Avisa a la esfera que cambió la voz (para actualizar su selector). */
    @Volatile var voiceChanged: (() -> Unit)? = null
}
