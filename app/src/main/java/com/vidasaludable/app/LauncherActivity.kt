package com.vidasaludable.app

import android.app.Activity
import android.content.Intent
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.os.Build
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

    private lateinit var dateView: TextView
    private lateinit var nextView: TextView

    private val tick = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: android.content.Context, i: Intent) = updateClock()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        // Fondo: el mismo fondo de pantalla del teléfono, con barras transparentes.
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(56), dp(18), dp(28))
            // Sombra suave arriba y abajo para que se lean el reloj y los nombres sobre cualquier fondo.
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0x55000000, 0x10000000, 0x10000000, 0x66000000),
            )
        }
        clock = TextView(this).apply {
            textSize = 78f
            typeface = android.graphics.Typeface.create("sans-serif-thin", android.graphics.Typeface.NORMAL)
            setTextColor(android.graphics.Color.WHITE)
            setShadowLayer(12f, 0f, 2f, 0x99000000.toInt())
            gravity = Gravity.CENTER_HORIZONTAL
            includeFontPadding = false
        }
        dateView = TextView(this).apply {
            textSize = 17f
            typeface = android.graphics.Typeface.create("sans-serif-light", android.graphics.Typeface.NORMAL)
            setTextColor(android.graphics.Color.WHITE)
            setShadowLayer(8f, 0f, 1f, 0x99000000.toInt())
            gravity = Gravity.CENTER_HORIZONTAL
        }
        status = TextView(this).apply {
            textSize = 13f
            setTextColor(android.graphics.Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(6), dp(14), dp(6))
            background = Ui.rounded("#33FFFFFF", dp(16).toFloat())
        }
        nextView = TextView(this).apply {
            textSize = 14f
            setTextColor(android.graphics.Color.WHITE)
            setShadowLayer(8f, 0f, 1f, 0x99000000.toInt())
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(10), 0, 0)
            setOnClickListener { startActivity(Intent(this@LauncherActivity, MainActivity::class.java)) }
        }
        root.addView(clock)
        root.addView(dateView)
        // Barra de búsqueda de Google (abre el navegador en Google).
        root.addView(TextView(this).apply {
            text = "🔍  Buscar en Google"
            textSize = 16f
            setTextColor(android.graphics.Color.parseColor("#5F6368"))
            setPadding(dp(20), dp(14), dp(20), dp(14))
            background = Ui.rounded("#F2FFFFFF", dp(28).toFloat())
            elevation = dp(3).toFloat()
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(18) }
            setOnClickListener { openGoogle() }
        })
        root.addView(nextView)
        root.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(14), 0, dp(18))
            addView(status)
        })
        grid = GridLayout(this).apply { columnCount = 4 }
        root.addView(ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            addView(grid)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        })
        setContentView(root)
    }

    private fun updateClock() {
        val now = Date()
        clock.text = DateFormat.getTimeFormat(this).format(now)
        dateView.text = java.text.SimpleDateFormat("EEEE, d 'de' MMMM", java.util.Locale("es", "CO")).format(now)
            .replaceFirstChar { it.uppercase() }
    }

    override fun onStart() {
        super.onStart()
        val f = android.content.IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK); addAction(Intent.ACTION_TIME_CHANGED); addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(tick, f, RECEIVER_NOT_EXPORTED) else registerReceiver(tick, f)
        updateClock()
    }

    override fun onStop() {
        try { unregisterReceiver(tick) } catch (_: Exception) {}
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        updateClock()
        nextView.text = ""
        if (prefs.agendaEnabled) Thread {
            val now = System.currentTimeMillis()
            val ev = Agenda.today(this).firstOrNull { it.end > now }
            val fmt = DateFormat.getTimeFormat(this)
            runOnUiThread {
                nextView.text = if (ev == null) "📅 Nada más en tu agenda hoy" else
                    (if (ev.begin <= now) "▶ Ahora: " else "📅 ${fmt.format(Date(ev.begin))}  ") + ev.title
            }
        }.start()
        // Sin avisos en el inicio: solo los iconos grises dicen qué está bloqueado.
        status.text = ""
        (status.parent as? View)?.visibility = View.GONE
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
            .map { App(it.activityInfo.packageName, it.activityInfo.name, it.loadLabel(pm).toString(), it.loadIcon(pm)) }
            .sortedBy { it.label.lowercase() }
    }

    /** Motivo del bloqueo, o null si la app se puede abrir ahora. */
    private fun blockReason(pkg: String): String? = when {
        GuardAccessibilityService.alwaysBlocked(pkg) -> "Esta app está bloqueada siempre."
        Usage.isResearchMode(prefs) && !Usage.allowedDuringResearch(this, prefs, pkg) -> "Modo investigación hasta la medianoche."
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
                    imageAlpha = 80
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
                setTextColor(if (reason != null) 0x99FFFFFF.toInt() else android.graphics.Color.WHITE)
                setShadowLayer(6f, 0f, 1f, 0xAA000000.toInt())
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

    private fun openGoogle() {
        val web = Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://www.google.com/"))
        val tries = if (Usage.isResearchMode(prefs)) listOf(web)
        else listOf(Intent(Intent.ACTION_WEB_SEARCH).setPackage("com.google.android.googlequicksearchbox"), web)
        for (i in tries) {
            try { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return } catch (_: Exception) {}
        }
    }

    private fun barButton(text: String, onClick: () -> Unit) = TextView(this).apply {
        this.text = text
        textSize = 14f
        setTextColor(android.graphics.Color.WHITE)
        setPadding(dp(14), dp(10), dp(14), dp(10))
        background = Ui.rounded("#33000000", dp(20).toFloat())
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(4), 0, dp(4), 0) }
        gravity = Gravity.CENTER
        setOnClickListener { onClick() }
    }

    companion object {
        const val REQ_HOME = 7301

        /**
         * Abre directamente la ventana de Android "¿Usar como app de inicio?".
         * Si el teléfono no la tiene, abre Ajustes > Pantalla de inicio.
         * Mientras tanto el guardián deja libre esa pantalla unos minutos.
         */
        fun openHomeSettings(activity: Activity) {
            Prefs(activity).homeSetupUntil = System.currentTimeMillis() + 3 * 60_000L
            if (Build.VERSION.SDK_INT >= 29) {
                try {
                    val rm = activity.getSystemService(android.app.role.RoleManager::class.java)
                    if (rm != null && rm.isRoleAvailable(android.app.role.RoleManager.ROLE_HOME) &&
                        !rm.isRoleHeld(android.app.role.RoleManager.ROLE_HOME)
                    ) {
                        activity.startActivityForResult(rm.createRequestRoleIntent(android.app.role.RoleManager.ROLE_HOME), REQ_HOME)
                        return
                    }
                } catch (_: Exception) {}
            }
            openHomeSettingsScreen(activity)
        }

        fun openHomeSettingsScreen(activity: Activity) {
            Prefs(activity).homeSetupUntil = System.currentTimeMillis() + 3 * 60_000L
            try { activity.startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) }
            catch (_: Exception) { activity.startActivity(Intent(Settings.ACTION_SETTINGS)) }
        }

        fun isDefaultHome(activity: Activity): Boolean {
            val r = activity.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
            return r?.activityInfo?.packageName == activity.packageName
        }
    }
}
