package com.vidasaludable.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.provider.Settings

/**
 * Compromiso de 30 días: el bloqueo de incógnito y la protección contra desinstalar duran 30 días
 * y luego se apagan solos, salvo que se renueven.
 */
object Commitment {

    const val DAYS = 30
    private const val DAY_MS = 86_400_000L

    fun start(prefs: Prefs) {
        if (prefs.commitmentStart == 0L) prefs.commitmentStart = System.currentTimeMillis()
    }

    fun active(prefs: Prefs): Boolean {
        val s = prefs.commitmentStart
        return s == 0L || System.currentTimeMillis() < s + DAYS * DAY_MS
    }

    fun daysLeft(prefs: Prefs): Int {
        val s = prefs.commitmentStart.takeIf { it > 0 } ?: System.currentTimeMillis()
        val left = s + DAYS * DAY_MS - System.currentTimeMillis()
        return if (left <= 0) 0 else ((left + DAY_MS - 1) / DAY_MS).toInt()
    }

    fun renew(context: Context) {
        val prefs = Prefs(context)
        prefs.commitmentStart = System.currentTimeMillis()
        prefs.commitmentEndedHandled = false
        Owner.sync(context)
    }

    /** Si ya pasaron los 30 días, apaga incógnito bloqueado y anti desinstalación (una sola vez). */
    fun check(context: Context) {
        val prefs = Prefs(context)
        start(prefs)
        if (active(prefs) || prefs.commitmentEndedHandled) return
        prefs.commitmentEndedHandled = true
        try {
            if (Owner.isOwner(context)) Owner.release(context)
            val dpm = context.getSystemService(DevicePolicyManager::class.java)
            val admin = Owner.admin(context)
            if (dpm.isAdminActive(admin)) dpm.removeActiveAdmin(admin)
        } catch (_: Exception) {}
        notify(context, "Terminaron tus 30 días 🎉",
            "Se apagaron el bloqueo de incógnito y la protección contra desinstalar. Puedes renovarlos en Filtros.")
    }

    /** ¿El guardián está encendido en Ajustes de accesibilidad? (aunque Android no lo haya iniciado aún) */
    fun guardianEnabled(context: Context): Boolean {
        val list = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return list.contains("${context.packageName}/") && list.contains("GuardAccessibilityService")
    }

    fun notify(context: Context, title: String, text: String, intent: Intent = Intent(context, MainActivity::class.java)) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("avisos", "Avisos", NotificationManager.IMPORTANCE_HIGH))
        val pi = PendingIntent.getActivity(context, 901, intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
        nm.notify(title.hashCode(), Notification.Builder(context, "avisos")
            .setSmallIcon(R.drawable.ic_shield)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build())
    }
}
