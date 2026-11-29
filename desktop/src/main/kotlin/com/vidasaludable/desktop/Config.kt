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
}
