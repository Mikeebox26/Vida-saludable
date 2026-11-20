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
    }

    fun hasPermission(context: Context) =
        context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    /** Próximos eventos (sin los de todo el día) entre ahora y los próximos días. */
    fun upcoming(context: Context, days: Int = 7, limit: Int = 20): List<Event> {
        if (!hasPermission(context)) return emptyList()
        val now = System.currentTimeMillis()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, now - 60_000)
            ContentUris.appendId(it, now + days * 86_400_000L)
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
                    if (c.getInt(6) == 1) continue
                    out += Event(
                        c.getLong(0), c.getString(1) ?: "Evento", c.getString(2) ?: "", c.getString(3) ?: "",
                        c.getLong(4), c.getLong(5),
                    )
                }
            }
        } catch (_: Exception) {}
        return out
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
        val next = upcoming(context).firstOrNull { it.begin > now - 60_000 && it.key != prefs.lastFiredEvent } ?: run {
            am.cancel(pi); return
        }
        val show = PendingIntent.getActivity(
            context, 778, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        try {
            am.setAlarmClock(AlarmManager.AlarmClockInfo(maxOf(next.begin, now + 1000), show), pi)
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, maxOf(next.begin, now + 1000), pi)
        }
    }

    /** Hace sonar la alarma de este evento: pantalla completa con voz. */
    fun fire(context: Context, ev: Event) {
        val prefs = Prefs(context)
        prefs.lastFiredEvent = ev.key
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
            val ev = Agenda.upcoming(context, days = 1)
                .firstOrNull { it.begin <= now + 60_000 && it.end > now - 60_000 && it.key != prefs.lastFiredEvent }
            if (ev != null) Agenda.fire(context, ev)
        }
        Agenda.scheduleNext(context)
    }
}
