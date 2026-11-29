package com.vidasaludable.desktop

import java.net.HttpURLConnection
import java.net.URI
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/**
 * Lee el calendario de Google desde su "Dirección secreta en formato iCal". En el computador no hay un
 * calendario del sistema como en el celular, y así no hace falta guardar claves de Google en la app.
 */
object Ics {

    class Event(val uid: String, val title: String, val location: String, val description: String, val begin: Instant, val end: Instant) {
        val key get() = "$uid@${begin.epochSecond}"
    }

    fun download(url: String): String {
        val u = url.trim().replaceFirst(Regex("^webcal://", RegexOption.IGNORE_CASE), "https://")
        val c = URI(u).toURL().openConnection() as HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 30000
        c.setRequestProperty("User-Agent", "VidaSaludable")
        return c.inputStream.use { String(it.readAllBytes(), Charsets.UTF_8) }
    }

    /** Eventos con hora (no los de todo el día) que empiezan entre [from] y [to], ya con repeticiones. */
    fun events(text: String, from: Instant, to: Instant): List<Event> {
        val raw = parse(text)
        val overridden = raw.filter { it.recurrenceId != null }.map { it.uid to it.recurrenceId!!.toInstant() }.toSet()
        val out = mutableListOf<Event>()
        for (e in raw) {
            if (e.allDay || e.cancelled) continue
            val duration = if (e.end != null) ChronoUnit.SECONDS.between(e.start, e.end) else 3600L
            val rule = e.rrule
            val starts = if (rule == null || e.recurrenceId != null) listOf(e.start) else expand(e.start, rule, to)
            for (s in starts) {
                val i = s.toInstant()
                if (i < from || i > to) continue
                if (e.recurrenceId == null && (e.uid to i) in overridden) continue
                if (e.exdates.any { it.toInstant() == i }) continue
                out += Event(e.uid, e.summary, e.location, e.description, i, i.plusSeconds(duration))
            }
        }
        return out.sortedBy { it.begin }
    }

    // ---------- Lectura del formato iCal ----------

    private class Raw {
        var uid = ""; var summary = "(sin título)"; var location = ""; var description = ""
        lateinit var start: ZonedDateTime
        var end: ZonedDateTime? = null
        var allDay = false; var cancelled = false
        var rrule: Map<String, String>? = null
        var recurrenceId: ZonedDateTime? = null
        val exdates = mutableListOf<ZonedDateTime>()
    }

    private fun parse(text: String): List<Raw> {
        // Las líneas largas siguen en la siguiente si empieza con espacio.
        val lines = text.replace("\r\n", "\n").replace(Regex("\n[ \t]"), "").split('\n')
        val list = mutableListOf<Raw>()
        var cur: Raw? = null
        var hasStart = false
        for (line in lines) {
            if (line == "BEGIN:VEVENT") { cur = Raw(); hasStart = false; continue }
            if (line == "END:VEVENT") { if (cur != null && hasStart) list += cur; cur = null; continue }
            val e = cur ?: continue
            val colon = line.indexOf(':')
            if (colon < 0) continue
            val head = line.substring(0, colon)
            val value = line.substring(colon + 1)
            val name = head.substringBefore(';').uppercase()
            val params = head.split(';').drop(1).associate { it.substringBefore('=').uppercase() to it.substringAfter('=') }
            when (name) {
                "UID" -> e.uid = value
                "SUMMARY" -> e.summary = unescape(value)
                "LOCATION" -> e.location = unescape(value)
                "DESCRIPTION" -> e.description = unescape(value)
                "STATUS" -> e.cancelled = value.equals("CANCELLED", true)
                "DTSTART" -> {
                    e.allDay = params["VALUE"] == "DATE" || value.length == 8
                    time(value, params)?.let { e.start = it; hasStart = true }
                }
                "DTEND" -> e.end = time(value, params)
                "RRULE" -> e.rrule = value.split(';').associate { it.substringBefore('=').uppercase() to it.substringAfter('=') }
                "RECURRENCE-ID" -> e.recurrenceId = time(value, params)
                "EXDATE" -> value.split(',').forEach { v -> time(v, params)?.let { e.exdates += it } }
            }
        }
        return list
    }

    private fun unescape(s: String) =
        s.replace("\\n", "\n").replace("\\N", "\n").replace("\\,", ",").replace("\\;", ";").replace("\\\\", "\\")

    private val LOCAL = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")
    private val DATE = DateTimeFormatter.ofPattern("yyyyMMdd")

    private fun time(v: String, params: Map<String, String>): ZonedDateTime? = try {
        val s = v.trim()
        when {
            s.length == 8 -> LocalDate.parse(s, DATE).atStartOfDay(ZoneId.systemDefault())
            s.endsWith("Z") -> LocalDateTime.parse(s.dropLast(1), LOCAL).atZone(ZoneOffset.UTC).withZoneSameInstant(ZoneId.systemDefault())
            else -> {
                val zone = params["TZID"]?.let { runCatching { ZoneId.of(it.trim('"')) }.getOrNull() } ?: ZoneId.systemDefault()
                LocalDateTime.parse(s, LOCAL).atZone(zone)
            }
        }
    } catch (_: Exception) {
        null
    }

    // ---------- Repeticiones (diaria, semanal, mensual, anual) ----------

    private val DAYS = mapOf(
        "MO" to DayOfWeek.MONDAY, "TU" to DayOfWeek.TUESDAY, "WE" to DayOfWeek.WEDNESDAY, "TH" to DayOfWeek.THURSDAY,
        "FR" to DayOfWeek.FRIDAY, "SA" to DayOfWeek.SATURDAY, "SU" to DayOfWeek.SUNDAY,
    )

    private fun expand(start: ZonedDateTime, rule: Map<String, String>, to: Instant): List<ZonedDateTime> {
        val freq = rule["FREQ"] ?: return listOf(start)
        val interval = rule["INTERVAL"]?.toLongOrNull()?.coerceAtLeast(1) ?: 1
        val count = rule["COUNT"]?.toIntOrNull()
        val until = rule["UNTIL"]?.let { time(it, emptyMap())?.toInstant()?.let { u -> if (it.length == 8) u.plus(1, ChronoUnit.DAYS) else u } }
        val byDay = rule["BYDAY"]?.split(',')?.mapNotNull { DAYS[it.takeLast(2)] }?.toSet().orEmpty()
        val out = mutableListOf<ZonedDateTime>()
        var produced = 0
        fun add(t: ZonedDateTime): Boolean {
            if (t < start) return true
            if (until != null && t.toInstant() > until) return false
            if (count != null && produced >= count) return false
            produced++
            out += t
            return t.toInstant() <= to
        }
        var i = 0L
        loop@ while (i < 20000) {
            when (freq) {
                "DAILY" -> if (!add(start.plusDays(i * interval))) break@loop
                "WEEKLY" -> {
                    val weekStart = start.plusWeeks(i * interval).with(DayOfWeek.MONDAY)
                    val days = if (byDay.isEmpty()) listOf(start.dayOfWeek) else byDay.sorted()
                    for (d in days) if (!add(weekStart.with(d))) break@loop
                }
                "MONTHLY" -> if (!add(start.plusMonths(i * interval))) break@loop
                "YEARLY" -> if (!add(start.plusYears(i * interval))) break@loop
                else -> { add(start); break@loop }
            }
            i++
        }
        return out
    }
}
