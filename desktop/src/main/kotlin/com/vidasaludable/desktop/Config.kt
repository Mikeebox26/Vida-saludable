package com.vidasaludable.desktop

import com.vidasaludable.app.Shared
import java.io.File
import java.time.LocalDate
import java.util.Properties

/** Ajustes guardados en C:\ProgramData\VidaSaludable (solo un administrador puede borrarlos). */
object Config {

    val dir: File = File(
        System.getenv("ProgramData")?.let { "$it\\VidaSaludable" } ?: (System.getProperty("user.home") + "/.vidasaludable")
    ).apply { mkdirs() }

    private val file = File(dir, "ajustes.properties")
    private val p = Properties().apply { if (file.exists()) file.inputStream().use { load(it) } }

    @Synchronized private fun get(k: String): String? = p.getProperty(k)

    @Synchronized private fun set(k: String, v: String?) {
        if (v == null) p.remove(k) else p.setProperty(k, v)
        save()
    }

    @Synchronized fun save() {
        val tmp = File(dir, "ajustes.tmp")
        tmp.outputStream().use { p.store(it, "Vida Saludable") }
        if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
    }

    fun today(): String = LocalDate.now().toString()

    // ---------- PIN ----------
    val hasPin get() = get("pin") != null
    fun setPin(pin: String) = set("pin", Shared.pinHash(pin))
    fun checkPin(pin: String) = get("pin") == Shared.pinHash(pin)

    // ---------- Protección ----------
    var protectionOn: Boolean
        get() = get("proteccion") != "no"
        set(v) = set("proteccion", if (v) "si" else "no")

    /** Palabras prohibidas extra del usuario (además de las de ExplicitText). */
    var keywords: List<String>
        get() = (get("palabras") ?: Shared.DEFAULT_KEYWORDS).split(',').map { it.trim() }.filter { it.isNotEmpty() }
        set(v) = set("palabras", v.joinToString(","))

    /** Tema de color de la app ("Verde" por defecto) y modo oscuro. Se aplican al abrir la app. */
    var themeName: String
        get() = get("tema_color") ?: "Verde"
        set(v) = set("tema_color", v)

    var darkMode: Boolean
        get() = get("modo_oscuro") == "si"
        set(v) = set("modo_oscuro", if (v) "si" else null)

    /** Subtítulos de Crece TV: "" apagados, "es" o "en". Se recuerda la última elección. */
    var subtitles: String
        get() = get("subtitulos") ?: ""
        set(v) = set("subtitulos", v)

    /** Sitios bloqueados extra del usuario (dominios). También van al DNS y a las reglas de los navegadores. */
    var blockedSites: List<String>
        get() = (get("sitios") ?: "").split(',').map { it.trim() }.filter { it.isNotEmpty() }
        set(v) {
            val clean = v.map { com.vidasaludable.app.Blocklist.normalizeSite(it) }.filter { it.isNotEmpty() }.distinct()
            set("sitios", clean.joinToString(",").ifEmpty { null })
            com.vidasaludable.app.Blocklist.userSites = clean.toSet()
        }

    // ---------- Modo investigación ----------
    val researchMode get() = get("investigacion") == today()
    val researchTrigger get() = get("investigacion_por") ?: ""
    fun startResearch(trigger: String) {
        set("investigacion_por", trigger)
        set("investigacion", today())
    }

    // ---------- Uso del tiempo ----------
    /** Minutos de límite diario por programa (nombre del .exe en minúsculas). */
    var limits: Map<String, Int>
        get() = parseMap(get("limites")).mapValues { it.value.toInt() }
        set(v) = set("limites", v.entries.joinToString(";") { "${it.key}=${it.value}" })

    private var usageDay: String? = null
    private val usage = HashMap<String, Long>()

    /** Segundos de uso de hoy por programa. */
    @Synchronized fun usageToday(): Map<String, Long> {
        loadUsage()
        return HashMap(usage)
    }

    @Synchronized fun addUsage(exe: String, seconds: Long) {
        loadUsage()
        usage[exe] = (usage[exe] ?: 0L) + seconds
    }

    @Synchronized fun saveUsage() {
        loadUsage()
        p.setProperty("uso_dia", usageDay!!)
        p.setProperty("uso", usage.entries.joinToString(";") { "${it.key}=${it.value}" })
        save()
    }

    private fun loadUsage() {
        val t = today()
        if (usageDay == t) return
        usage.clear()
        if (get("uso_dia") == t) parseMap(get("uso")).forEach { (k, v) -> usage[k] = v }
        usageDay = t
    }

    private fun parseMap(s: String?): Map<String, Long> =
        (s ?: "").split(';').mapNotNull {
            val k = it.substringBefore('=').trim()
            val v = it.substringAfter('=', "").trim().toLongOrNull()
            if (k.isEmpty() || v == null) null else k to v
        }.toMap()

    // ---------- Agenda ----------
    /** Enlace privado en formato iCal de Google Calendar. */
    var icsUrl: String
        get() = get("agenda_ics") ?: ""
        set(v) = set("agenda_ics", v.trim().ifEmpty { null })

    fun wasFired(key: String) = (get("avisados") ?: "").split('|').contains(key)

    fun markFired(key: String) {
        val list = (get("avisados") ?: "").split('|').filter { it.isNotEmpty() }.takeLast(200) + key
        set("avisados", list.joinToString("|"))
    }

    // ---------- Lo que sí quiero ver ----------
    var wantTopics: Set<String>
        get() = (get("temas") ?: "").split('|').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        set(v) = set("temas", v.joinToString("|"))

    var topicIndex: Int
        get() = get("tema_turno")?.toIntOrNull() ?: 0
        set(v) = set("tema_turno", v.toString())

    // ---------- Pantalla de inicio ----------
    /** Abrir la pantalla de inicio al encender el computador. */
    var launcherOnStart: Boolean
        get() = get("inicio_al_encender") != "no"
        set(v) = set("inicio_al_encender", if (v) "si" else "no")

    /** Imagen de fondo elegida para el escritorio Vida Saludable (vacío = el fondo de Windows). */
    var deskWallpaper: String
        get() = get("fondo_escritorio").orEmpty()
        set(v) = set("fondo_escritorio", v)

    var hideDesktop: Boolean
        get() = get("ocultar_escritorio") == "si"
        set(v) = set("ocultar_escritorio", if (v) "si" else "no")

    // ---------- Cuenta de Google ----------
    /** Clave de API de Anthropic para la esfera de IA (no se respalda en Google). */
    var anthropicKey: String
        get() = Secret.reveal(get("clave_ia").orEmpty())
        set(v) = set("clave_ia", Secret.protect(v.trim()))

    /** Clave de Gemini (Google AI Studio) para la esfera de IA, cifrada con DPAPI. */
    var geminiKey: String
        get() = Secret.reveal(get("clave_gemini").orEmpty())
        set(v) = set("clave_gemini", Secret.protect(v.trim()))

    var geminiModel: String
        get() = get("modelo_gemini").orEmpty().ifBlank { "gemini-2.5-flash" }
        set(v) = set("modelo_gemini", v.trim())

    /** La esfera puede ver la pantalla (solo si la persona lo permite). */
    var aiSeeScreen: Boolean
        get() = get("ia_ve_pantalla") == "si"
        set(v) = set("ia_ve_pantalla", if (v) "si" else "no")

    /** Voz natural de Gemini (si falla, la voz de Windows). */
    var aiNaturalVoice: Boolean
        get() = get("ia_voz_natural") != "no"
        set(v) = set("ia_voz_natural", if (v) "si" else "no")

    /** Voz del asistente (voces de Gemini): Kore por defecto; ver Gemini.VOICES. */
    var aiVoice: String
        get() = get("ia_voz").orEmpty().ifBlank { "Kore" }
        set(v) = set("ia_voz", v)

    /** Notas por día (JSON). Ver Notes. */
    var notesJson: String
        get() = get("notas").orEmpty()
        set(v) = set("notas", v)

    var showOrb: Boolean
        get() = get("esfera_ia") != "no"
        set(v) = set("esfera_ia", if (v) "si" else "no")

    var googleEmail: String
        get() = get("google_correo") ?: ""
        set(v) = set("google_correo", v.ifEmpty { null })

    /** Cuenta propia de la app (correo y contraseña) en este computador. La contraseña se guarda como huella PBKDF2. */
    var accountEmail: String
        get() = get("cuenta_correo") ?: ""
        set(v) = set("cuenta_correo", v.trim().lowercase().ifEmpty { null })
    var accountHash: String
        get() = get("cuenta_huella") ?: ""
        set(v) = set("cuenta_huella", v.ifEmpty { null })
    /** Hay sesión abierta con la cuenta propia (se cierra con "Cerrar sesión"). */
    var accountSignedIn: Boolean
        get() = get("cuenta_sesion") == "si"
        set(v) = set("cuenta_sesion", if (v) "si" else null)

    /** Cuenta de Facebook con la que inició sesión (solo nombre y correo). */
    var facebookName: String
        get() = get("facebook_nombre") ?: ""
        set(v) = set("facebook_nombre", v.ifEmpty { null })
    var facebookEmail: String
        get() = get("facebook_correo") ?: ""
        set(v) = set("facebook_correo", v.ifEmpty { null })

    /** Si Google dio permiso de leer el calendario al iniciar sesión. */
    var googleCalendar: Boolean
        get() = get("google_calendario") == "si"
        set(v) = set("google_calendario", if (v) "si" else null)

    var googleRefreshToken: String
        get() = get("google_token") ?: ""
        set(v) = set("google_token", v.ifEmpty { null })

    /** ID de cliente propio (si no vino puesto en el instalador). */
    var googleClientId: String
        get() = get("google_cliente") ?: ""
        set(v) = set("google_cliente", v.trim().ifEmpty { null })

    var googleClientSecret: String
        get() = get("google_secreto") ?: ""
        set(v) = set("google_secreto", v.trim().ifEmpty { null })

    /** Clave propia de la API de YouTube (opcional). */
    var youtubeKey: String
        get() = get("youtube_clave") ?: ""
        set(v) = set("youtube_clave", v.trim().ifEmpty { null })

    /** Canales favoritos de YouTube sano. */
    var favChannels: Set<String>
        get() = (get("canales") ?: "").split('|').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        set(v) = set("canales", v.joinToString("|"))

    /** Si se abre youtube.com en el navegador, se va a YouTube sano dentro de la app. */
    var redirectYoutube: Boolean
        get() = get("youtube_desvio") != "no"
        set(v) = set("youtube_desvio", if (v) "si" else "no")

    var autoUpdate: Boolean
        get() = get("auto_actualizar") != "no"
        set(v) = set("auto_actualizar", if (v) "si" else "no")

    var lastBackup: String
        get() = get("respaldo") ?: ""
        set(v) = set("respaldo", v)

    /** Ajustes que se guardan en la cuenta de Google (no el uso del día ni las claves). */
    private val BACKUP_KEYS = listOf("pin", "palabras", "sitios", "tema_color", "modo_oscuro", "limites", "agenda_ics", "temas", "inicio_al_encender", "ocultar_escritorio", "canales", "youtube_desvio", "notas", "ia_voz")

    @Synchronized fun exportBackup(): String {
        val out = Properties()
        for (k in BACKUP_KEYS) p.getProperty(k)?.let { out.setProperty(k, it) }
        val w = java.io.StringWriter()
        out.store(w, "Ajustes de Vida Saludable")
        return w.toString()
    }

    @Synchronized fun importBackup(text: String) {
        val inp = Properties().apply { load(java.io.StringReader(text)) }
        for (k in BACKUP_KEYS) inp.getProperty(k)?.let { p.setProperty(k, it) }
        save()
    }
}
