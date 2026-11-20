package com.vidasaludable.app

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent

/** Administrador del dispositivo: mientras está activo, la app no se puede desinstalar. */
class AdminReceiver : DeviceAdminReceiver() {
    override fun onDisableRequested(context: Context, intent: Intent): CharSequence =
        "Si desactivas esto, Vida Saludable se podrá desinstalar. ¿Seguro que es lo que quieres para ti?"
}
