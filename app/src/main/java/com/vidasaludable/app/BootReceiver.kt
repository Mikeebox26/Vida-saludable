package com.vidasaludable.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Al encender el teléfono o actualizar la app, vuelve a encender el filtro. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (Prefs(context).filterEnabled) {
            try { FilterVpnService.startIfAllowed(context) } catch (_: Exception) {}
        }
    }
}
