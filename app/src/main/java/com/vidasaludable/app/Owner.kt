package com.vidasaludable.app

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.UserManager

/**
 * "Control total": cuando Vida Saludable es propietaria del dispositivo (se activa una sola vez con ADB),
 * puede pausar apps como Bienestar digital (ícono gris con candado), apagar el incógnito de Chrome de verdad,
 * dejar la VPN siempre activa y evitar que se desinstale.
 */
object Owner {

    const val ADB_COMMAND = "adb shell dpm set-device-owner com.vidasaludable.app/.AdminReceiver"

    private val BROWSERS_WITH_POLICIES = listOf(
        "com.android.chrome", "com.chrome.beta", "com.chrome.dev", "com.chrome.canary",
        "com.brave.browser", "com.brave.browser_beta", "com.microsoft.emmx",
    )

    fun admin(context: Context) = ComponentName(context, AdminReceiver::class.java)

    private fun dpm(context: Context) = context.getSystemService(DevicePolicyManager::class.java)

    fun isOwner(context: Context) = dpm(context).isDeviceOwnerApp(context.packageName)

    /** Aplica todo según el estado actual. Seguro de llamar muchas veces. */
    fun sync(context: Context) {
        if (!isOwner(context)) return
        val dpm = dpm(context)
        val admin = admin(context)
        val prefs = Prefs(context)
        val committed = Commitment.active(prefs)
        try { dpm.setUninstallBlocked(admin, context.packageName, committed) } catch (_: Exception) {}
        // Permite fijar la alarma de la agenda en pantalla (modo kiosco) hasta que se marque el check.
        try { dpm.setLockTaskPackages(admin, arrayOf(context.packageName)) } catch (_: Exception) {}

        // Filtro: VPN siempre activa y sin poder cambiarla desde Ajustes.
        try {
            if (prefs.filterEnabled) {
                dpm.setAlwaysOnVpnPackage(admin, context.packageName, false)
                dpm.addUserRestriction(admin, UserManager.DISALLOW_CONFIG_VPN)
            } else {
                dpm.setAlwaysOnVpnPackage(admin, null, false)
                dpm.clearUserRestriction(admin, UserManager.DISALLOW_CONFIG_VPN)
            }
        } catch (_: Exception) {}

        // Navegadores: incógnito apagado, sin DNS cifrado, búsqueda segura y YouTube restringido.
        val policies = Bundle().apply {
            putInt("IncognitoModeAvailability", 1)
            putString("DnsOverHttpsMode", "off")
            putBoolean("ForceGoogleSafeSearch", true)
            putInt("ForceYouTubeRestrict", 2)
            putBoolean("BrowserGuestModeEnabled", false)
        }
        if (!committed) policies.remove("IncognitoModeAvailability")
        for (b in BROWSERS_WITH_POLICIES) {
            try { dpm.setApplicationRestrictions(admin, b, policies) } catch (_: Exception) {}
        }

        // Apps en pausa (gris con candado).
        val want = wantedSuspended(context, prefs)
        val have = prefs.suspended
        val toResume = have - want
        val toPause = want - have
        try {
            if (toResume.isNotEmpty()) dpm.setPackagesSuspended(admin, toResume.toTypedArray(), false)
            val failed = if (toPause.isNotEmpty()) dpm.setPackagesSuspended(admin, toPause.toTypedArray(), true).toSet() else emptySet()
            prefs.suspended = (have - toResume) + (toPause - failed)
        } catch (_: Exception) {}
    }

    /** En modo investigación: todo lo que no está permitido. Siempre: apps de citas e incógnito. */
    private fun wantedSuspended(context: Context, prefs: Prefs): Set<String> {
        val launchable = context.packageManager
            .queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { it.activityInfo.packageName }
            .toSet() - context.packageName
        val always = launchable.filter {
            it in GuardAccessibilityService.PRIVATE_ONLY_APPS || it in GuardAccessibilityService.DATING_APPS ||
                it in GuardAccessibilityService.LOAN_APPS ||
                GuardAccessibilityService.DATING_HINTS.any { h -> it.lowercase().contains(h) } ||
                GuardAccessibilityService.LOAN_HINTS.any { h -> it.lowercase().contains(h) }
        }.toSet()
        if (!Usage.isResearchMode(prefs)) return always
        return always + launchable.filter { !Usage.allowedDuringResearch(context, prefs, it) }
    }

    /** Quita el control total (con PIN desde la app). Deja todo como estaba. */
    fun release(context: Context) {
        if (!isOwner(context)) return
        val dpm = dpm(context)
        val admin = admin(context)
        val prefs = Prefs(context)
        try { dpm.setPackagesSuspended(admin, prefs.suspended.toTypedArray(), false) } catch (_: Exception) {}
        prefs.suspended = emptySet()
        for (b in BROWSERS_WITH_POLICIES) {
            try { dpm.setApplicationRestrictions(admin, b, Bundle()) } catch (_: Exception) {}
        }
        try { dpm.setAlwaysOnVpnPackage(admin, null, false) } catch (_: Exception) {}
        try { dpm.clearUserRestriction(admin, UserManager.DISALLOW_CONFIG_VPN) } catch (_: Exception) {}
        try { dpm.setUninstallBlocked(admin, context.packageName, false) } catch (_: Exception) {}
        @Suppress("DEPRECATION")
        dpm.clearDeviceOwnerApp(context.packageName)
    }
}
