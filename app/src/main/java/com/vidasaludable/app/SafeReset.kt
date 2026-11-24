package com.vidasaludable.app

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import com.vidasaludable.app.HomeInfo.voiceOn
import com.vidasaludable.app.Routine.routineVoice

/**
 * Versión de emergencia (pedido de Mateo, 2026-11-24): al instalar esta versión se apaga TODO una sola vez,
 * sin pedir PIN, para que el teléfono vuelva a usarse normal. Después cada cosa se puede volver a encender
 * desde la app. El PIN guardado no se borra.
 */
object SafeReset {
    private const val KEY = "reset_todo_apagado_v1"

    fun applyOnce(context: Context): Boolean {
        val c = context.applicationContext
        val sp = c.getSharedPreferences("vida_saludable", Context.MODE_PRIVATE)
        if (sp.getBoolean(KEY, false)) return false
        sp.edit().putBoolean(KEY, true).commit()
        val p = Prefs(c)
        try {
            p.filterEnabled = false
            p.lockEnabled = false
            p.unlockRequestedAt = 0L
            p.limits = emptyMap()
            p.researchDay = ""
            p.researchEndedDay = Usage.today()
            p.agendaEnabled = false
            p.activeEvent = null
            p.mediaGuard = false
            p.mediaStrict = false
            p.blockShorts = false
            p.cleanAlgorithm = false
            p.trainAlgorithm = false
            // Compromiso de 30 días terminado: sin bloqueo de incógnito ni protección contra desinstalar.
            p.commitmentStart = 1L
            p.commitmentEndedHandled = true
        } catch (_: Exception) {}
        try { Routine.setEnabled(c, false); c.routineVoice = false } catch (_: Exception) {}
        try { c.voiceOn = false } catch (_: Exception) {}
        try { MediaGuard.stop(c) } catch (_: Exception) {}
        try { c.startService(Intent(c, FilterVpnService::class.java).setAction(FilterVpnService.ACTION_STOP)) } catch (_: Exception) {}
        try { if (Owner.isOwner(c)) Owner.release(c) } catch (_: Exception) {}
        try {
            val dpm = c.getSystemService(DevicePolicyManager::class.java)
            val admin = Owner.admin(c)
            if (dpm != null && dpm.isAdminActive(admin)) dpm.removeActiveAdmin(admin)
        } catch (_: Exception) {}
        try { Agenda.scheduleNext(c) } catch (_: Exception) {}
        try {
            Commitment.notify(c, "Vida Saludable: todo apagado",
                "Esta versión apagó el filtro, el guardián, los límites, la agenda, las rutinas y el detector de fotos. " +
                    "Tu teléfono funciona normal. Puedes volver a encender lo que quieras desde la app.")
        } catch (_: Exception) {}
        return true
    }

    /** El guardián se apaga a sí mismo una vez tras el reinicio de emergencia. */
    fun guardShouldStop(context: Context): Boolean {
        val sp = context.applicationContext.getSharedPreferences("vida_saludable", Context.MODE_PRIVATE)
        if (sp.getBoolean("guardian_apagado_v1", false)) return false
        sp.edit().putBoolean("guardian_apagado_v1", true).commit()
        return true
    }
}
