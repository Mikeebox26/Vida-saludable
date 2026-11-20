package com.vidasaludable.app

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.CalendarContract

/**
 * Agenda con alarma: lee los eventos del calendario del teléfono (Google Calendar se sincroniza aquí)
 * y, a la hora de cada evento, abre la alarma a pantalla completa.
 */
object Agenda {

    class Event(val id: Long, val title: String, val description: String, val location: String, val begin: Long, val end: Long) {
        val key get() = "$id@$begin"
        /** Minutos antes del inicio en que el calendario avisa (el recordatorio más temprano). 0 = sin recordatorio. */
        var reminderMin: Int = 0
        /** Hora a la que salta la alarma. */
        fun trigger(prefs: Prefs) =
            if (prefs.alarmAtReminder && reminderMin in 1..MAX_REMINDER_MIN) begin - reminderMin * 60_000L else begin
    }

    fun hasPermission(context: Context) =
        context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    /** Próximos eventos (sin los de todo el día) entre ahora y los próximos días. */
    fun upcoming(context: Context, days: Int = 7, limit: Int = 20): List<Event> {
        val now = System.currentTimeMillis()
        return query(context, now - 60_000, now + days * 86_400_000L, limit)
    }

    /** Rutina de hoy: todos los eventos de hoy (también los que ya pasaron). */
    fun today(context: Context): List<Event> {
        val start = java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
        return query(context, start, start + 86_400_000L, 50, includeAllDay = true)
    }

    private fun query(context: Context, from: Long, to: Long, limit: Int, includeAllDay: Boolean = false): List<Event> {
        if (!hasPermission(context)) return emptyList()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, from)
            ContentUris.appendId(it, to)
        }.build()
        val cols = arrayOf(
            CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.TITLE,
            CalendarContract.Instances.DESCRIPTION, CalendarContract.Instances.EVENT_LOCATION,
            CalendarContract.Instances.BEGIN, CalendarContract.Instances.END, CalendarContract.Instances.ALL_DAY,
        )
        val out = mutableListOf<Event>()
        try {
            context.contentResolver.query(uri, cols, null, null, "${CalendarContract.Instances.BEGIN} ASC")?.use { c ->
                while (c.moveToNext() && out.size < limit) {
                    if (c.getInt(6) == 1 && !includeAllDay) continue
                    out += Event(
                        c.getLong(0), c.getString(1) ?: "Evento", c.getString(2) ?: "", c.getString(3) ?: "",
                        c.getLong(4), c.getLong(5),
                    )
                }
            }
        } catch (_: Exception) {}
        out.forEach { it.reminderMin = reminderMinutes(context, it.id) }
        return out
    }

    /** El recordatorio más temprano del evento (lo que hace aparecer la notificación del calendario). */
    private fun reminderMinutes(context: Context, eventId: Long): Int {
        var max = 0
        try {
            context.contentResolver.query(
                CalendarContract.Reminders.CONTENT_URI,
                arrayOf(CalendarContract.Reminders.MINUTES, CalendarContract.Reminders.METHOD),
                "${CalendarContract.Reminders.EVENT_ID} = ?", arrayOf(eventId.toString()), null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val m = c.getInt(0)
                    val method = c.getInt(1)
                    if (m in 1..1440 && method != CalendarContract.Reminders.METHOD_EMAIL && m > max) max = m
                }
            }
        } catch (_: Exception) {}
        return max
    }

    /** Programa la alarma del siguiente evento que aún no ha sonado. */
    fun scheduleNext(context: Context) {
        val prefs = Prefs(context)
        val am = context.getSystemService(AlarmManager::class.java)
        val pi = PendingIntent.getBroadcast(
            context, 777, Intent(context, AgendaReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        if (!prefs.agendaEnabled) { am.cancel(pi); return }
        val now = System.currentTimeMillis()
        val fired = prefs.firedEvents
        // Solo alarmas que aún no sonaron y cuya hora no pasó hace más de unos minutos
        // (antes, eventos ya pasados se turnaban y la alarma saltaba sin parar).
        val next = upcoming(context).filter { it.key !in fired && it.end > now && it.trigger(prefs) >= now - LATE_MS }
            .minByOrNull { it.trigger(prefs) } ?: run { am.cancel(pi); return }
        val at = next.trigger(prefs)
        val show = PendingIntent.getActivity(
            context, 778, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        try {
            am.setAlarmClock(AlarmManager.AlarmClockInfo(maxOf(at, now + 1000), show), pi)
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, maxOf(at, now + 1000), pi)
        }
    }

    /** Hace sonar la alarma de este evento: pantalla completa con voz. */
    fun fire(context: Context, ev: Event) {
        val prefs = Prefs(context)
        prefs.lastFiredEvent = ev.key
        markFired(prefs, ev.key)
        prefs.activeEvent = listOf(ev.title, ev.description, ev.location, ev.begin.toString()).joinToString("\u001F")
        prefs.activeEventSince = System.currentTimeMillis()
        val intent = EventAlarmActivity.intent(context)
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Alarmas de la agenda", NotificationManager.IMPORTANCE_HIGH).apply {
                setBypassDnd(true)
            }
        )
        val full = PendingIntent.getActivity(context, 779, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_shield)
            .setContentTitle("Es hora de: ${ev.title}")
            .setContentText(ev.description.ifBlank { "Toca para abrir" })
            .setCategory(Notification.CATEGORY_ALARM)
            .setFullScreenIntent(full, true)
            .setContentIntent(full)
            .setOngoing(true)
            .build()
        nm.notify(NOTIF_ID, n)
        try { context.startActivity(intent) } catch (_: Exception) {}
    }

    /** Guarda el evento como ya sonado y olvida los de hace más de 2 días. */
    fun markFired(prefs: Prefs, key: String) {
        val old = System.currentTimeMillis() - 2 * 86_400_000L
        prefs.firedEvents = prefs.firedEvents.filter { (it.substringAfter('@').toLongOrNull() ?: 0L) > old }.toSet() + key
    }

    /** Una alarma que no sonó a tiempo (teléfono apagado, etc.) solo se recupera dentro de este margen. */
    const val LATE_MS = 10 * 60_000L

    /** Recordatorios de más de 2 horas (p. ej. "1 día antes") no adelantan la alarma: suena a la hora del evento. */
    const val MAX_REMINDER_MIN = 120

    fun clearNotification(context: Context) =
        context.getSystemService(NotificationManager::class.java).cancel(NOTIF_ID)

    const val CHANNEL = "agenda"
    private const val NOTIF_ID = 42
}

/** Recibe la alarma del sistema a la hora del evento. */
class AgendaReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val prefs = Prefs(context)
        if (prefs.agendaEnabled) {
            val now = System.currentTimeMillis()
            val fired = prefs.firedEvents
            val ev = Agenda.upcoming(context, days = 2)
                .filter { it.key !in fired && it.end > now && it.trigger(prefs) in (now - Agenda.LATE_MS)..(now + 60_000) }
                .minByOrNull { it.trigger(prefs) }
            if (ev != null) Agenda.fire(context, ev)
        }
        Agenda.scheduleNext(context)
    }
}
