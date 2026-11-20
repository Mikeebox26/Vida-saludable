package com.vidasaludable.app

import android.app.Activity
import android.content.Intent
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.provider.Settings
import android.text.format.DateFormat
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.vidasaludable.app.Ui.dp
import com.vidasaludable.app.Ui.label
import java.util.Date

/**
 * Pantalla de inicio de Vida Saludable (opcional). Muestra todas las apps:
 * las bloqueadas se ven grises, transparentes y con candado. No necesita quitar cuentas.
 */
class LauncherActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var grid: GridLayout
    private lateinit var clock: TextView
    private lateinit var status: TextView

    private data class App(val pkg: String, val activity: String, val label: String, val icon: Drawable)

    private var apps: List<App> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(android.graphics.Color.parseColor("#0F2A24"))
            setPadding(dp(16), dp(36), dp(16), dp(12))
        }
        clock = label("", 44f, "#FFFFFF", bold = true)
        status = label("", 14f, "#B2DFDB").apply { setPadding(0, dp(2), 0, dp(14)) }
        root.addView(clock)
        root.addView(status)
        grid = GridLayout(this).apply { columnCount = 4 }
        root.addView(ScrollView(this).apply {
            addView(grid)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        })
        val bar = LinearLayout(this).apply { gravity = Gravity.CENTER; setPadding(0, dp(8), 0, 0) }
        bar.addView(barButton("🌿 Vida Saludable") { startActivity(Intent(this, MainActivity::class.java)) })
        bar.addView(barButton("⚙ Cambiar inicio") { openHomeSettings(this) })
        root.addView(bar)
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        clock.text = DateFormat.getTimeFormat(this).format(Date())
        status.text = when {
            Usage.isResearchMode(prefs) -> "📚 Modo investigación: solo lo esencial hasta la medianoche"
            else -> "Las apps en gris con 🔒 están bloqueadas"
        }
        Thread {
            val list = loadApps()
            runOnUiThread { apps = list; render() }
        }.start()
        if (apps.isNotEmpty()) render()
    }

    @Deprecated("API de Activity")
    override fun onBackPressed() { /* es la pantalla de inicio: atrás no hace nada */ }

    private fun loadApps(): List<App> {
        val pm = packageManager
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(main, 0)
            .filter { it.activityInfo.packageName != packageName }
            .map { App(it.activityInfo.packageName, it.activityInfo.name, it.loadLabel(pm).toString(), it.loadIcon(pm)) }
            .sortedBy { it.label.lowercase() }
    }

    /** Motivo del bloqueo, o null si la app se puede abrir ahora. */
    private fun blockReason(pkg: String): String? = when {
        GuardAccessibilityService.alwaysBlocked(pkg) -> "Esta app está bloqueada siempre."
        Usage.isResearchMode(prefs) && !Usage.allowedDuringResearch(this, prefs, pkg) -> "Modo investigación hasta la medianoche."
        Usage.hasPermission(this) && Usage.overLimit(this, prefs, pkg) -> "Ya usaste el tiempo de hoy de esta app."
        else -> null
    }

    private fun render() {
        grid.removeAllViews()
        val cell = (resources.displayMetrics.widthPixels - dp(32)) / 4
        for (app in apps) {
            val reason = blockReason(app.pkg)
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(4), dp(8), dp(4), dp(8))
                layoutParams = GridLayout.LayoutParams().apply { width = cell }
            }
            val frame = FrameLayout(this)
            val icon = ImageView(this).apply {
                setImageDrawable(app.icon.constantState?.newDrawable()?.mutate() ?: app.icon)
                layoutParams = FrameLayout.LayoutParams(dp(52), dp(52))
                if (reason != null) {
                    colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
                    imageAlpha = 90
                }
            }
            frame.addView(icon)
            if (reason != null) frame.addView(TextView(this).apply {
                text = "🔒"
                textSize = 16f
                layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.END)
            })
            box.addView(frame)
            box.addView(TextView(this).apply {
                text = app.label
                textSize = 12f
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                gravity = Gravity.CENTER
                setTextColor(android.graphics.Color.parseColor(if (reason != null) "#6B8F87" else "#FFFFFF"))
                setPadding(0, dp(4), 0, 0)
            })
            box.setOnClickListener { open(app) }
            grid.addView(box)
        }
    }

    private fun open(app: App) {
        val reason = blockReason(app.pkg)
        if (reason != null) {
            startActivity(Intent(this, BlockedActivity::class.java)
                .putExtra(BlockedActivity.EXTRA_REASON, reason)
                .putExtra(BlockedActivity.EXTRA_APP, app.label))
            return
        }
        try {
            startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .setClassName(app.pkg, app.activity).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED))
        } catch (_: Exception) {
            Toast.makeText(this, "No se pudo abrir", Toast.LENGTH_SHORT).show()
        }
    }

    private fun barButton(text: String, onClick: () -> Unit) = TextView(this).apply {
        this.text = text
        textSize = 14f
        setTextColor(android.graphics.Color.WHITE)
        setPadding(dp(14), dp(10), dp(14), dp(10))
        background = Ui.rounded("#1F4A40", dp(20).toFloat())
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(4), 0, dp(4), 0) }
        gravity = Gravity.CENTER
        setOnClickListener { onClick() }
    }

    companion object {
        fun openHomeSettings(activity: Activity) {
            try { activity.startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) }
            catch (_: Exception) { activity.startActivity(Intent(Settings.ACTION_SETTINGS)) }
        }

        fun isDefaultHome(activity: Activity): Boolean {
            val r = activity.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
            return r?.activityInfo?.packageName == activity.packageName
        }
    }
}
