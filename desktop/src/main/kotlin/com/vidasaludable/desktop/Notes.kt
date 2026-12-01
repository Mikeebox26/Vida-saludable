package com.vidasaludable.desktop

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Notas por día: cada nota tiene fecha, hora opcional y si ya se cumplió. Se guardan en los ajustes (y van en el
 * respaldo de Google). El asistente puede crearlas, leerlas, marcarlas y borrarlas.
 */
object Notes {

    class Note(val id: Int, val date: LocalDate, val time: String, val text: String, val done: Boolean)

    private val es = Locale.forLanguageTag("es")
    private val dayFmt = DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", es)

    @Synchronized fun all(): List<Note> = (Json.parse(Config.notesJson.ifBlank { "[]" }) as? List<*>).orEmpty().mapNotNull { o ->
        val m = o as? Map<*, *> ?: return@mapNotNull null
        try {
            Note((m["id"] as Number).toInt(), LocalDate.parse(m["fecha"].toString()), m["hora"]?.toString().orEmpty(),
                m["texto"]?.toString().orEmpty(), m["hecha"] == true)
        } catch (_: Exception) { null }
    }.sortedWith(compareBy({ it.date }, { it.time.ifEmpty { "99" } }, { it.id }))

    @Synchronized private fun save(list: List<Note>) {
        Config.notesJson = Json.write(list.map { mapOf("id" to it.id, "fecha" to it.date.toString(), "hora" to it.time, "texto" to it.text, "hecha" to it.done) })
        listeners.forEach { runCatching { it() } }
    }

    /** Avisos para refrescar la pantalla de notas cuando el asistente cambia algo. */
    val listeners = java.util.concurrent.CopyOnWriteArrayList<() -> Unit>()

    fun of(date: LocalDate) = all().filter { it.date == date }

    @Synchronized fun add(text: String, date: LocalDate, time: String = ""): Note {
        val list = all()
        val n = Note((list.maxOfOrNull { it.id } ?: 0) + 1, date, normTime(time), text.trim(), false)
        save(list + n)
        return n
    }

    @Synchronized fun setDone(id: Int, done: Boolean = true): Boolean {
        val list = all()
        if (list.none { it.id == id }) return false
        save(list.map { if (it.id == id) Note(it.id, it.date, it.time, it.text, done) else it })
        return true
    }

    @Synchronized fun remove(id: Int): Boolean {
        val list = all()
        if (list.none { it.id == id }) return false
        save(list.filter { it.id != id })
        return true
    }

    /** "8", "8:30", "20.15", "8 pm" → "08:00", "08:30", "20:15", "20:00". Vacío si no se entiende. */
    fun normTime(raw: String): String {
        val t = raw.trim().lowercase()
        val m = Regex("(\\d{1,2})(?:[:.h](\\d{2}))?\\s*(a\\.?\\s*m\\.?|p\\.?\\s*m\\.?|am|pm)?").find(t) ?: return ""
        var h = m.groupValues[1].toInt()
        val min = m.groupValues[2].ifEmpty { "0" }.toInt()
        val ampm = m.groupValues[3].replace(Regex("[.\\s]"), "")
        if (ampm == "pm" && h < 12) h += 12
        if (ampm == "am" && h == 12) h = 0
        if (h > 23 || min > 59) return ""
        return LocalTime.of(h, min).toString()
    }

    private val DAYS = mapOf("lunes" to DayOfWeek.MONDAY, "martes" to DayOfWeek.TUESDAY, "miercoles" to DayOfWeek.WEDNESDAY,
        "jueves" to DayOfWeek.THURSDAY, "viernes" to DayOfWeek.FRIDAY, "sabado" to DayOfWeek.SATURDAY, "domingo" to DayOfWeek.SUNDAY)

    private fun plain(s: String) = java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").trim()

    /** Entiende "hoy", "mañana", "pasado mañana", "ayer", "el viernes", "2026-12-24", "24/12" o "24/12/2026". */
    fun parseDate(raw: String, today: LocalDate = LocalDate.now()): LocalDate? {
        val s = plain(raw)
        if (s.isEmpty() || s == "hoy") return today
        if (s.contains("pasado manana")) return today.plusDays(2)
        if (s.contains("manana")) return today.plusDays(1)
        if (s.contains("anteayer")) return today.minusDays(2)
        if (s.contains("ayer")) return today.minusDays(1)
        Regex("(\\d{4})-(\\d{1,2})-(\\d{1,2})").find(s)?.let { m ->
            return runCatching { LocalDate.of(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt()) }.getOrNull()
        }
        Regex("(\\d{1,2})/(\\d{1,2})(?:/(\\d{2,4}))?").find(s)?.let { m ->
            val y = m.groupValues[3].ifEmpty { today.year.toString() }.toInt().let { if (it < 100) it + 2000 else it }
            return runCatching { LocalDate.of(y, m.groupValues[2].toInt(), m.groupValues[1].toInt()) }.getOrNull()
        }
        DAYS.entries.firstOrNull { s.contains(it.key) }?.let { (_, dow) ->
            var d = today
            while (d.dayOfWeek != dow) d = d.plusDays(1)
            return if (s.contains("proximo") || s.contains("siguiente")) (if (d == today) d.plusWeeks(1) else d) else d
        }
        return null
    }

    fun dayName(d: LocalDate): String {
        val today = LocalDate.now()
        val base = dayFmt.format(d)
        return when (d) {
            today -> "hoy, $base"
            today.plusDays(1) -> "mañana, $base"
            today.minusDays(1) -> "ayer, $base"
            else -> base
        }
    }

    fun line(n: Note) = "#${n.id} " + (if (n.time.isNotEmpty()) "${n.time} " else "") + n.text + if (n.done) " (hecha)" else ""

    /** Texto de las notas para el asistente: de un día, de varios días o con una palabra. */
    fun describe(from: LocalDate, days: Int, search: String = ""): String {
        val q = plain(search)
        val list = all().filter { !it.date.isBefore(from) && it.date.isBefore(from.plusDays(days.toLong())) }
            .filter { q.isEmpty() || plain(it.text).contains(q) }
        if (list.isEmpty()) return if (days == 1) "No hay notas para ${dayName(from)}." else "No hay notas en esos días."
        return list.groupBy { it.date }.entries.joinToString("\n") { (d, ns) -> "${dayName(d)}:\n" + ns.joinToString("\n") { "  " + line(it) } }
    }

    /** Busca en todas las notas (para "¿qué anoté sobre…?"). */
    fun search(q: String): String {
        val p = plain(q)
        val list = all().filter { plain(it.text).contains(p) }.takeLast(30)
        return if (list.isEmpty()) "No encontré notas con “$q”." else list.joinToString("\n") { "${dayName(it.date)}: ${line(it)}" }
    }
}
