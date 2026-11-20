package com.vidasaludable.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Al encender el teléfono o actualizar la app, vuelve a encender el filtro. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        try { Owner.sync(context) } catch (_: Exception) {}
        try { Agenda.scheduleNext(context) } catch (_: Exception) {}
        if (Prefs(context).filterEnabled) {
            try { FilterVpnService.startIfAllowed(context) } catch (_: Exception) {}
        }
    }
}
