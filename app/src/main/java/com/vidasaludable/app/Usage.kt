package com.vidasaludable.app

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Process
import android.view.inputmethod.InputMethodManager
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Tiempo de uso por app, límites diarios y modo investigación. */
object Usage {

    fun hasPermission(context: Context): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java)
        @Suppress("DEPRECATION")
        val mode = ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun today(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private fun midnight(): Long = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    /** Milisegundos en primer plano hoy, por app. */
    fun todayUsage(context: Context): Map<String, Long> {
        if (!hasPermission(context)) return emptyMap()
        val usm = context.getSystemService(UsageStatsManager::class.java)
        val now = System.currentTimeMillis()
        val events = usm.queryEvents(midnight(), now)
        val started = HashMap<String, Long>()
        val total = HashMap<String, Long>()
        val e = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            val pkg = e.packageName ?: continue
            when (e.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> if (pkg !in started) started[pkg] = e.timeStamp
                UsageEvents.Event.ACTIVITY_PAUSED, UsageEvents.Event.ACTIVITY_STOPPED -> {
                    val s = started.remove(pkg) ?: continue
                    total[pkg] = (total[pkg] ?: 0L) + (e.timeStamp - s)
                }
            }
        }
        for ((pkg, s) in started) total[pkg] = (total[pkg] ?: 0L) + (now - s)
        return total.filterKeys { it != context.packageName && !isSystemNoise(context, it) }
    }

    private fun isSystemNoise(context: Context, pkg: String) =
        pkg == "com.android.systemui" || pkg in launchers(context)

    // ---------- Modo investigación ----------

    fun isResearchMode(prefs: Prefs) = prefs.researchDay == today()

    fun startResearchMode(prefs: Prefs, trigger: String) {
        prefs.researchDay = today()
        prefs.researchTrigger = trigger
    }

    /** ¿Sobrepasó esta app su límite de hoy? */
    fun overLimit(context: Context, prefs: Prefs, pkg: String): Boolean {
        val limitMin = prefs.limits[pkg] ?: return false
        val used = todayUsage(context)[pkg] ?: 0L
        return used >= limitMin * 60_000L
    }

    private val CALL_APPS = setOf(
        "com.android.phone", "com.android.server.telecom", "com.android.incallui", "com.android.dialer",
        "com.google.android.dialer", "com.android.contacts", "com.google.android.contacts",
        "com.oplus.dialer", "com.coloros.dialer", "com.oplus.incallui",
    )
    private val MESSAGE_APPS = setOf(
        // WhatsApp y WhatsApp Business quedan bloqueados en modo investigación (pedido de Mateo): solo SMS.
        "com.google.android.apps.messaging", "com.android.mms",
        "com.oplus.mms", "com.coloros.mms",
    )
    private val HOME_HINTS = listOf(
        "launcher", "assistantscreen", "quicksearchbox", "recents", "wallpaper", "systemui",
        "com.oplus.uiengine", "com.coloros.smartsidebar", "com.oplus.smartsidebar", "permissioncontroller",
        "packageinstaller", "appdetail",
    )
    private val MAP_APPS = setOf("com.google.android.apps.maps", "com.waze")

    /** Apps que siempre funcionan: el sistema, el teclado, el inicio, Ajustes, navegadores y esta app. */
    fun allowedDuringResearch(context: Context, prefs: Prefs, pkg: String): Boolean {
        if (pkg == context.packageName || pkg == "android" || pkg == "com.android.systemui") return true
        if (pkg in launchers(context) || pkg in keyboards(context)) return true
        // Pantalla de inicio, recientes y panel de widgets del teléfono (Oppo/ColorOS y otros): nunca se tapan.
        if (HOME_HINTS.any { pkg.lowercase().contains(it) }) return true
        // Teclados (también el "teclado seguro" de Oppo/ColorOS que sale al escribir el PIN).
        val p = pkg.lowercase()
        if (p.contains("keyboard") || p.contains("inputmethod") || p.contains(".ime") || p.contains("swiftkey") || p.contains("gboard")) return true
        if (pkg in Scope.SETTINGS_PACKAGES || pkg.contains("settings") || pkg.contains("packageinstaller")) return true
        if (pkg in Scope.browsers(context) && pkg !in GuardAccessibilityService.PRIVATE_ONLY_APPS) return true
        val mode = prefs.exceptionsMode
        if (mode <= 1 && (pkg in CALL_APPS || pkg in dialers(context))) return true
        if (mode <= 1 && Scope.isFinance(pkg)) return true
        if (mode == 0 && (pkg in MESSAGE_APPS || pkg in smsApps(context) || pkg in MAP_APPS)) return true
        return false
    }

    private fun handlers(context: Context, intent: Intent) =
        context.packageManager.queryIntentActivities(intent, 0).map { it.activityInfo.packageName }.toSet()

    fun launchers(context: Context) =
        handlers(context, Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))

    private fun dialers(context: Context) = handlers(context, Intent(Intent.ACTION_DIAL))

    private fun smsApps(context: Context) = handlers(context, Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")))

    private fun keyboards(context: Context) =
        context.getSystemService(InputMethodManager::class.java).enabledInputMethodList.map { it.packageName }.toSet()

    fun format(ms: Long): String {
        val min = ms / 60_000
        return if (min < 60) "$min min" else "${min / 60} h ${min % 60} min"
    }
}
