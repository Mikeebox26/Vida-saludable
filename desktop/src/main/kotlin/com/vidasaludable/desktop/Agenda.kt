package com.vidasaludable.desktop

import java.time.Instant
import java.time.temporal.ChronoUnit

/** Revisa la agenda: baja el calendario cada 10 minutos y abre la alarma a pantalla completa al empezar un evento. */
object Agenda {

    @Volatile var upcoming: List<Ics.Event> = emptyList()
        private set
    /** Eventos de este mes y el siguiente, para el calendario de la pantalla de inicio. */
    @Volatile var calendar: List<Ics.Event> = emptyList()
        private set
    @Volatile var lastError: String? = null
        private set

    private var lastDownload = 0L
    private var text: String? = null

    fun start() {
        Thread({
            while (true) {
                try { tick() } catch (e: Exception) { Log.w("agenda: ${e.message}") }
                Thread.sleep(15_000)
            }
        }, "agenda").apply { isDaemon = true; start() }
    }

    /** Vuelve a bajar el calendario ahora (al guardar el enlace). */
    fun refresh() { lastDownload = 0 }

    private var googleEvents: List<Ics.Event>? = null

    /**
     * Eventos entre [from] y [to] para el asistente. Si el rango sale de lo que ya está guardado (este mes y el
     * siguiente) y hay calendario de Google, se lee directo; con el enlace iCal se usa el texto ya bajado.
     */
    fun between(from: Instant, to: Instant): List<Ics.Event> {
        val cached = (calendar + upcoming).distinctBy { it.key }
        val cachedFrom = cached.minOfOrNull { it.begin }
        val cachedTo = cached.maxOfOrNull { it.begin }
        val covered = cachedFrom != null && cachedTo != null && from >= java.time.LocalDate.now().withDayOfMonth(1)
            .atStartOfDay(java.time.ZoneId.systemDefault()).toInstant() && to <= cachedTo
        val list = when {
            covered -> cached
            Google.calendarReady -> Google.calendarEvents(from, to)
            text != null -> Ics.events(text!!, from, to)
            else -> cached
        }
        return list.filter { it.end > from && it.begin < to }.sortedBy { it.begin }
    }

    /** Con la cuenta de Google y permiso del calendario se lee directo; si no, por el enlace iCal secreto. */
    private fun tick() {
        val useGoogle = Google.calendarReady
        val url = Config.icsUrl
        if (!useGoogle && url.isBlank()) { upcoming = emptyList(); calendar = emptyList(); return }
        val now = System.currentTimeMillis()
        val nowI = Instant.now()
        val monthStart = java.time.LocalDate.now().withDayOfMonth(1).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant()
        val from = monthStart.minus(7, ChronoUnit.DAYS)
        val to = monthStart.plus(70, ChronoUnit.DAYS)
        val stale = now - lastDownload > (if (useGoogle) 5 else 10) * 60_000
        if (useGoogle) {
            if (googleEvents == null || stale) {
                lastDownload = now
                try { googleEvents = Google.calendarEvents(minOf(from, nowI.minus(1, ChronoUnit.DAYS)), maxOf(to, nowI.plus(8, ChronoUnit.DAYS))); lastError = null }
                catch (e: Exception) { lastError = "No se pudo leer Google Calendar: ${e.message}" }
            }
        } else if (text == null || stale) {
            lastDownload = now
            try {
                text = Ics.download(url)
                lastError = null
            } catch (e: Exception) {
                lastError = "No se pudo leer el calendario: ${e.message}"
            }
        }
        val events: List<Ics.Event>
        if (useGoogle) {
            val all = googleEvents ?: return
            events = all.filter { it.begin >= nowI.minus(1, ChronoUnit.DAYS) && it.begin <= nowI.plus(7, ChronoUnit.DAYS) }
            calendar = all.filter { it.begin >= from && it.begin <= to }
        } else {
            val t = text ?: return
            events = Ics.events(t, nowI.minus(1, ChronoUnit.DAYS), nowI.plus(7, ChronoUnit.DAYS))
            calendar = Ics.events(t, from, to)
        }
        upcoming = events.filter { it.end > nowI }.take(30)
        // Abre la alarma si el evento empezó hace menos de 10 minutos y aún no se avisó.
        for (e in events) {
            val since = ChronoUnit.SECONDS.between(e.begin, nowI)
            if (since in 0..600 && !Config.wasFired(e.key)) {
                Config.markFired(e.key)
                AlarmWindow.open(e)
            }
        }
    }
}
