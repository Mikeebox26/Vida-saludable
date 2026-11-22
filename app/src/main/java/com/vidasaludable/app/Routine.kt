package com.vidasaludable.app

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.util.Calendar

/**
 * Cada 3 horas durante el día (8:00, 11:00, 14:00, 17:00 y 20:00) un aviso con una rutina saludable corta:
 * pausa activa, caminar, agua, descanso de los ojos, respiración. Usa el nombre que la persona escribió
 * en Alimentación. En modo discreto nunca nombra enfermedades.
 */
object Routine {
    val HOURS = listOf(8, 11, 14, 17, 20)
    private const val KEY_ON = "rutina_activa"
    private const val CHANNEL = "rutina"

    fun enabled(c: Context) = NutritionTips.prefs(c).getBoolean(KEY_ON, true)
    fun setEnabled(c: Context, on: Boolean) {
        NutritionTips.prefs(c).edit().putBoolean(KEY_ON, on).apply()
        schedule(c)
    }

    fun schedule(c: Context) {
        val am = c.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(
            c, 7501, Intent(c, RoutineReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        if (!enabled(c)) { am.cancel(pi); return }
        val now = System.currentTimeMillis()
        val next = (0..1).flatMap { d ->
            HOURS.map { h ->
                Calendar.getInstance().apply {
                    add(Calendar.DAY_OF_YEAR, d)
                    set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
                }.timeInMillis
            }
        }.filter { it > now + 5_000 }.minOrNull() ?: return
        try {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pi)
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pi)
        }
    }

    /** El texto de la rutina para esta hora (título, texto). */
    fun forNow(c: Context, cal: Calendar = Calendar.getInstance()): Pair<String, String> {
        val p = NutritionTips.prefs(c)
        val name = p.getString("nombre", "")?.trim().orEmpty()
        val hi = if (name.isNotEmpty()) "$name, " else ""
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        val day = cal.get(Calendar.DAY_OF_YEAR)
        val sugar = p.getBoolean("diabetes", false) || p.getBoolean("prediabetes", false)
        val disc = NutritionTips.discreet(c)
        val water = String.format(java.util.Locale("es"), "%.1f", NutritionTips.waterLiters(c))

        val pool: List<Pair<String, String>> = when (hour) {
            in 6..9 -> listOf(
                "☀️ Empieza con energía" to "${hi}antes de mirar el celular, toma un vaso de agua y estira brazos y espalda 1 minuto.",
                "🧘 Respira" to "${hi}haz 5 respiraciones profundas: 4 segundos tomando aire, 6 soltándolo. Luego planea tu día.",
            )
            in 10..12 -> listOf(
                "🙆 Pausa activa" to "${hi}te recomiendo una pausa activa de 3 minutos: gira el cuello despacio, sube y baja los hombros 10 veces y estira las muñecas. Se puede en la oficina.",
                "👀 Descansa los ojos" to "${hi}mira algo a más de 6 metros durante 20 segundos y parpadea varias veces. Tus ojos llevan horas en la pantalla.",
                "💧 Agua" to "${hi}ya van tres horas: tómate un vaso de agua. La meta de hoy son unos $water litros.",
            )
            in 13..15 -> listOf(
                "🚶 Camina un poco" to "${hi}después del almuerzo camina 10 minutos, aunque sea por el pasillo o la escalera." +
                    if (sugar) (if (disc) " Te ayuda a cuidarte." else " Ayuda a bajar el azúcar.") else "",
                "🙆 Pausa activa" to "${hi}ponte de pie, estira los brazos hacia arriba, toca la punta de los pies y haz 10 sentadillas suaves.",
                "🪑 Postura" to "${hi}revisa cómo estás sentado: espalda apoyada, pies en el piso y la pantalla a la altura de los ojos.",
            )
            in 16..18 -> listOf(
                "🙆 Pausa activa" to "${hi}llevas varias horas: levántate, estira la espalda y camina 5 minutos. Vuelves con la mente más clara.",
                "🍎 Antojo de la tarde" to "${hi}si te da hambre, que sea fruta, yogur o maní. Y un vaso de agua primero.",
                "👀 Descansa los ojos" to "${hi}cierra los ojos 30 segundos y luego mira lejos. Suelta el celular un momento.",
            )
            else -> listOf(
                "🌙 Prepárate para dormir" to "${hi}empieza a bajar el ritmo: luz suave, nada de pantallas una hora antes de dormir y una cena ligera.",
                "📖 Desconéctate" to "${hi}deja el celular cargando lejos de la cama y lee, conversa o estira 5 minutos.",
            )
        }
        return pool[day % pool.size]
    }

    fun notifyNow(c: Context) {
        val (title, text) = forNow(c)
        val nm = c.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Rutina saludable cada 3 horas", NotificationManager.IMPORTANCE_DEFAULT))
        val pi = PendingIntent.getActivity(
            c, 7502, Intent(c, NutritionActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE,
        )
        nm.notify(7503, Notification.Builder(c, CHANNEL)
            .setSmallIcon(R.drawable.ic_shield)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build())
    }
}

class RoutineReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val c = context.applicationContext
        Routine.schedule(c)
        if (!Routine.enabled(c)) return
        try { Routine.notifyNow(c) } catch (_: Exception) {}
    }
}
