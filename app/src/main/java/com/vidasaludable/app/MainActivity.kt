package com.vidasaludable.app

import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import com.vidasaludable.app.Ui.card
import com.vidasaludable.app.Ui.cardHeader
import com.vidasaludable.app.Ui.dp
import com.vidasaludable.app.Ui.label
import com.vidasaludable.app.Ui.primaryButton

/** Pantalla de inicio: acceso a Filtros y a Uso del tiempo. */
class MainActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var content: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        @Suppress("DEPRECATION")
        window.statusBarColor = Color.parseColor(Ui.GREEN_DARK)
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 2)
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(32))
        }
        setContentView(ScrollView(this).apply {
            setBackgroundColor(Color.parseColor(Ui.BG))
            addView(content)
        })
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        content.removeAllViews()

        // Cabecera
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.gradient(dp(24).toFloat())
            setPadding(dp(20), dp(24), dp(20), dp(22))
        }
        head.addView(label("🌿  Vida Saludable", 26f, "#FFFFFF", bold = true))
        head.addView(label("Tu tiempo y tu mente, de vuelta en tus manos.", 15f, "#E0F2F1").apply {
            setPadding(0, dp(6), 0, 0)
        })
        content.addView(head)

        // Modo investigación activo
        if (Usage.isResearchMode(prefs)) {
            val banner = card().apply { background = Ui.rounded(Ui.AMBER_BG, dp(20).toFloat(), "#FFCC80", dp(1)) }
            banner.addView(label("📚  Modo investigación activo", 17f, Ui.AMBER, bold = true))
            banner.addView(label(
                "Se acabó el tiempo de ${Scope.label(this, prefs.researchTrigger)}. Hasta la medianoche solo funcionan el navegador " +
                    "(sin YouTube, redes ni juegos) y las apps esenciales.",
                14f, Ui.TEXT,
            ).apply { setPadding(0, dp(6), 0, 0) })
            content.addView(banner)
        }

        // Filtros
        val dpm = getSystemService(DevicePolicyManager::class.java)
        val adminOn = dpm.isAdminActive(ComponentName(this, AdminReceiver::class.java))
        val done = listOf(FilterVpnService.running, GuardAccessibilityService.running, adminOn, prefs.lockEnabled).count { it }
        val filters = card()
        filters.addView(cardHeader("🛡", "Filtros", done == 4))
        filters.addView(label(
            "Bloqueo de sitios para adultos, incógnito, protección contra desinstalar y PIN. $done de 4 activos.",
            14f, Ui.MUTED,
        ).apply { setPadding(0, dp(8), 0, 0) })
        filters.addView(primaryButton("Abrir filtros") { startActivity(Intent(this, FiltersActivity::class.java)) })
        content.addView(filters)

        // Uso del tiempo
        val usage = card()
        usage.addView(cardHeader("⏱", "Uso del tiempo", if (prefs.limits.isEmpty()) null else true))
        if (!Usage.hasPermission(this)) {
            usage.addView(label("Mira cuánto tiempo pasas en cada app y ponles un máximo diario.", 14f, Ui.MUTED)
                .apply { setPadding(0, dp(8), 0, 0) })
        } else {
            val data = Usage.todayUsage(this)
            val total = data.values.sum()
            usage.addView(label("Hoy: ${Usage.format(total)} en el teléfono", 15f, Ui.TEXT, bold = true)
                .apply { setPadding(0, dp(8), 0, dp(4)) })
            data.entries.sortedByDescending { it.value }.take(3).forEach { (pkg, ms) ->
                val pct = if (total > 0) ms * 100 / total else 0
                usage.addView(label("• ${Scope.label(this, pkg)}: ${Usage.format(ms)} ($pct %)", 14f, Ui.MUTED))
            }
            usage.addView(label("Límites diarios: ${prefs.limits.size} apps", 14f, Ui.MUTED).apply { setPadding(0, dp(4), 0, 0) })
        }
        usage.addView(primaryButton("Ver uso y límites") { startActivity(Intent(this, UsageActivity::class.java)) })
        content.addView(usage)
    }
}
