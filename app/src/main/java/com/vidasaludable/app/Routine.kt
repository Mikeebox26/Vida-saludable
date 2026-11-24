package com.vidasaludable.app

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/**
 * Rutinas saludables: cepillarse, ejercicio de mañana y de noche, agua, lectura, celular fuera del cuarto…
 * A la hora de cada una llega un aviso (y la voz, si está encendida) con un botón "Hecho".
 * También lleva los días limpio: desde cuándo la persona no recae.
 * Todo se guarda solo en el teléfono.
 */
object Routine {

    data class Item(
        val id: String,
        val emoji: String,
        val title: String,
        val detail: String,
        val hour: Int,
        val minute: Int,
        val enabled: Boolean = true,
    ) {
        val time get() = String.format(java.util.Locale.US, "%d:%02d", hour, minute)
        fun toJson() = JSONObject().put("id", id).put("emoji", emoji).put("title", title).put("detail", detail)
            .put("hour", hour).put("minute", minute).put("enabled", enabled)
    }

    val DEFAULTS = listOf(
        Item("dientes_am", "🪥", "Cepillarme los dientes", "Dos minutos, con calma. Empieza el día cuidándote.", 6, 30),
        Item("ejercicio_am", "🏃", "Ejercicio de la mañana", "15 minutos: 20 sentadillas, 10 flexiones, 30 segundos de plancha y estiramientos. Repite 3 veces.", 6, 40),
        Item("agua_cama", "💧", "Agua y cama tendida", "Un vaso de agua y tender la cama: la primera victoria del día. Aún sin redes.", 7, 0),
        Item("dientes_almuerzo", "🪥", "Cepillarme después del almuerzo", "Dientes limpios y una pausa de 5 minutos lejos de la pantalla.", 13, 30),
        Item("pausa_tarde", "🚶", "Pausa activa", "Camina 10 minutos o estira cuello, hombros y espalda. Mira lejos para descansar los ojos.", 16, 0),
        Item("ejercicio_pm", "🏋️", "Ejercicio de la noche", "20 minutos: caminar rápido, saltar lazo o rutina en casa. El ejercicio baja la ansiedad y las ganas de recaer.", 19, 0),
        Item("lectura", "📖", "Leer 15 minutos", "Un capítulo de un libro de la sección Lecturas, en papel o sin notificaciones.", 21, 0),
        Item("dientes_pm", "🪥", "Cepillarme los dientes (noche)", "Dientes, cara lavada y ropa de dormir.", 21, 30),
        Item("celular_fuera", "📵", "Celular fuera del cuarto", "Deja el celular cargando lejos de la cama. Escribe 3 cosas por las que agradeces hoy.", 21, 45),
    )

    private const val PREFS = "rutinas"
    private const val CHANNEL = "rutinas"
    const val ACTION_DONE = "com.vidasaludable.app.RUTINA_HECHA"
    const val EXTRA_ID = "id"

    fun sp(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun enabled(c: Context) = sp(c).getBoolean("activas", true)
    fun setEnabled(c: Context, on: Boolean) { sp(c).edit().putBoolean("activas", on).apply(); schedule(c) }

    var Context.routineVoice: Boolean
        get() = sp(this).getBoolean("voz", true)
        set(v) { sp(this).edit().putBoolean("voz", v).apply() }

    fun items(c: Context): List<Item> {
        val raw = sp(c).getString("lista", null) ?: return DEFAULTS
        return try {
            val a = JSONArray(raw)
            (0 until a.length()).map { i ->
                val o = a.getJSONObject(i)
                Item(o.getString("id"), o.optString("emoji", "✅"), o.getString("title"), o.optString("detail", ""),
                    o.getInt("hour"), o.getInt("minute"), o.optBoolean("enabled", true))
            }.sortedBy { it.hour * 60 + it.minute }
        } catch (_: Exception) { DEFAULTS }
    }

    fun save(c: Context, list: List<Item>) {
        val a = JSONArray(); list.sortedBy { it.hour * 60 + it.minute }.forEach { a.put(it.toJson()) }
        sp(c).edit().putString("lista", a.toString()).apply()
        schedule(c)
    }

    fun resetDefaults(c: Context) { sp(c).edit().remove("lista").apply(); schedule(c) }

    private fun today() = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())

    fun isDone(c: Context, id: String) = sp(c).getStringSet("hechas_" + today(), emptySet())!!.contains(id)

    fun markDone(c: Context, id: String) {
        val key = "hechas_" + today()
        val set = HashSet(sp(c).getStringSet(key, emptySet())!!); set += id
        val e = sp(c).edit()
        // Solo se guardan los últimos días.
        sp(c).all.keys.filter { it.startsWith("hechas_") && it != key && it < "hechas_" + daysAgo(30) }.forEach { e.remove(it) }
        e.putStringSet(key, set).apply()
        try { c.getSystemService(NotificationManager::class.java)?.cancel(id.hashCode()) } catch (_: Exception) {}
    }

    private fun daysAgo(n: Int): String {
        val cal = Calendar.getInstance(); cal.add(Calendar.DAY_OF_YEAR, -n)
        return java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(cal.time)
    }

    /** Cuántas rutinas activas se hicieron hoy (hechas, total). */
    fun progress(c: Context): Pair<Int, Int> {
        val on = items(c).filter { it.enabled }
        return on.count { isDone(c, it.id) } to on.size
    }

    /** Días seguidos con al menos la mitad de las rutinas hechas (sin contar hoy si aún no se cumple). */
    fun streak(c: Context): Int {
        val on = items(c).filter { it.enabled }
        if (on.isEmpty()) return 0
        var n = 0
        val cal = Calendar.getInstance()
        val fmt = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
        for (d in 0 until 30) {
            val set = sp(c).getStringSet("hechas_" + fmt.format(cal.time), emptySet())!!
            val ok = on.count { it.id in set } * 2 >= on.size
            if (ok) n++ else if (d > 0) break
            cal.add(Calendar.DAY_OF_YEAR, -1)
        }
        return n
    }

    // ---------- Días limpio ----------

    fun cleanSince(c: Context): Long {
        val v = sp(c).getLong("limpio_desde", 0L)
        if (v == 0L) { val now = System.currentTimeMillis(); sp(c).edit().putLong("limpio_desde", now).apply(); return now }
        return v
    }

    fun cleanDays(c: Context) = ((System.currentTimeMillis() - cleanSince(c)) / 86_400_000L).toInt()

    fun bestDays(c: Context) = maxOf(sp(c).getInt("mejor_racha", 0), cleanDays(c))

    /** La persona recayó: empieza de nuevo, sin culpa. Se guarda la mejor racha. */
    fun relapse(c: Context) {
        sp(c).edit().putInt("mejor_racha", bestDays(c)).putLong("limpio_desde", System.currentTimeMillis())
            .putInt("recaidas", sp(c).getInt("recaidas", 0) + 1).apply()
    }

    // ---------- Avisos ----------

    fun schedule(c: Context) {
        val am = c.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(
            c, 7501, Intent(c, RoutineReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val list = items(c).filter { it.enabled }
        if (!enabled(c) || list.isEmpty()) { am.cancel(pi); return }
        val now = System.currentTimeMillis()
        val next = (0..1).flatMap { d ->
            list.map { r ->
                Calendar.getInstance().apply {
                    add(Calendar.DAY_OF_YEAR, d)
                    set(Calendar.HOUR_OF_DAY, r.hour); set(Calendar.MINUTE, r.minute); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
                }.timeInMillis
            }
        }.filter { it > now + 5_000 }.minOrNull() ?: return
        try {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pi)
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pi)
        }
    }

    /** Rutina que toca ahora (en los últimos 2 minutos). */
    fun dueNow(c: Context): Item? {
        val cal = Calendar.getInstance()
        val m = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        return items(c).filter { it.enabled }.firstOrNull { val t = it.hour * 60 + it.minute; m - t in 0..2 }
    }

    /** Próxima rutina de hoy que falta. */
    fun nextToday(c: Context): Item? {
        val cal = Calendar.getInstance()
        val m = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        return items(c).filter { it.enabled && !isDone(c, it.id) }.firstOrNull { it.hour * 60 + it.minute >= m }
    }

    fun notify(c: Context, r: Item) {
        val nm = c.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Rutinas saludables", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(c, 7502, Intent(c, RoutinesActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE)
        val done = PendingIntent.getBroadcast(c, r.id.hashCode(),
            Intent(c, RoutineReceiver::class.java).setAction(ACTION_DONE).putExtra(EXTRA_ID, r.id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val name = Prefs(c).userName
        val text = (if (name.isNotBlank()) "$name, " else "") + r.detail.replaceFirstChar { if (name.isNotBlank()) it.lowercaseChar() else it }
        nm.notify(r.id.hashCode(), Notification.Builder(c, CHANNEL)
            .setSmallIcon(R.drawable.ic_shield)
            .setContentTitle("${r.emoji} ${r.title}")
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "✓ Hecho", done).build())
            .setAutoCancel(true)
            .build())
        if (c.routineVoice) {
            val audio = c.getSystemService(android.media.AudioManager::class.java)
            val quiet = audio != null && (audio.ringerMode != android.media.AudioManager.RINGER_MODE_NORMAL ||
                audio.mode == android.media.AudioManager.MODE_IN_CALL || audio.mode == android.media.AudioManager.MODE_IN_COMMUNICATION)
            if (!quiet) HomeVoice.say(c, (if (name.isNotBlank()) "$name, " else "") + "es hora de: ${r.title}. ${r.detail}")
        }
    }
}

class RoutineReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val c = context.applicationContext
        if (intent.action == Routine.ACTION_DONE) {
            intent.getStringExtra(Routine.EXTRA_ID)?.let { Routine.markDone(c, it) }
            return
        }
        Routine.schedule(c)
        if (!Routine.enabled(c)) return
        try { Routine.dueNow(c)?.let { if (!Routine.isDone(c, it.id)) Routine.notify(c, it) } } catch (_: Exception) {}
    }
}
