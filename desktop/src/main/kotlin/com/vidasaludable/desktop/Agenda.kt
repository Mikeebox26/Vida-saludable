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

    private fun tick() {
        val url = Config.icsUrl
        if (url.isBlank()) { upcoming = emptyList(); calendar = emptyList(); return }
        val now = System.currentTimeMillis()
        if (text == null || now - lastDownload > 10 * 60_000) {
            lastDownload = now
            try {
                text = Ics.download(url)
                lastError = null
            } catch (e: Exception) {
                lastError = "No se pudo leer el calendario: ${e.message}"
            }
        }
        val t = text ?: return
        val nowI = Instant.now()
        val events = Ics.events(t, nowI.minus(1, ChronoUnit.DAYS), nowI.plus(7, ChronoUnit.DAYS))
        upcoming = events.filter { it.end > nowI }.take(30)
        val monthStart = java.time.LocalDate.now().withDayOfMonth(1).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant()
        calendar = Ics.events(t, monthStart.minus(7, ChronoUnit.DAYS), monthStart.plus(70, ChronoUnit.DAYS))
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
