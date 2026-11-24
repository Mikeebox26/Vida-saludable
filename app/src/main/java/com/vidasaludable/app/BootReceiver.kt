package com.vidasaludable.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Al encender el teléfono o actualizar la app, vuelve a encender el filtro. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Versión de emergencia: apaga todo una vez y no vuelve a encender nada.
        if (SafeReset.applyOnce(context)) return
        try { Commitment.check(context) } catch (_: Exception) {}
        try { Owner.sync(context) } catch (_: Exception) {}
        // Tras actualizar, algunos teléfonos apagan el servicio de accesibilidad: avisar para reactivarlo.
        if (!Commitment.guardianEnabled(context)) {
            Commitment.notify(context, "Reactiva el guardián",
                "Después de actualizar, el guardián quedó apagado. Toca aquí y actívalo en Accesibilidad para que los bloqueos funcionen.",
                Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        try { Agenda.scheduleNext(context) } catch (_: Exception) {}
        try { HomeInfo.scheduleVoice(context) } catch (_: Exception) {}
        try { Routine.schedule(context) } catch (_: Exception) {}
        if (Prefs(context).filterEnabled) {
            try { FilterVpnService.startIfAllowed(context) } catch (_: Exception) {}
        }
    }
}
