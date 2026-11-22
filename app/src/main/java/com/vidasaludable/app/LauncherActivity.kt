package com.vidasaludable.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.drawable.Drawable
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.text.format.DateFormat
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.vidasaludable.app.HomeInfo.voiceOn
import com.vidasaludable.app.Ui.dp
import java.util.Date
import kotlin.math.abs

/**
 * Pantalla de inicio de Vida Saludable (opcional), como la de un teléfono normal pero sin anuncios:
 * reloj, búsqueda de Google y widgets propios (clima, agua, consejo de alimentación según la hora
 * y agenda). Al deslizar hacia arriba sale el cajón con todas las apps: las bloqueadas grises con candado.
 */
class LauncherActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var clock: TextView
    private lateinit var dateView: TextView
    private lateinit var widgets: LinearLayout
    private lateinit var pager: android.widget.HorizontalScrollView
    private lateinit var dots: LinearLayout
    /** Página de widget que se ve ahora (un widget por página, se pasa deslizando a los lados). */
    private var page = 0
    private val bodyScrolls = mutableListOf<ScrollView>()
    private lateinit var dock: LinearLayout
    private lateinit var frequent: GridLayout
    private var frequentPkgs: List<String> = emptyList()
    /** Última app que se intentó abrir, para avisar si Android devolvió al inicio sin abrirla. */
    private var lastLaunchPkg: String? = null
    private var lastLaunchAt = 0L
    private lateinit var drawer: LinearLayout
    private lateinit var drawerScroll: ScrollView
    private lateinit var grid: GridLayout
    private lateinit var search: EditText

    private data class App(val pkg: String, val activity: String, val label: String, val icon: Drawable)

    private var apps: List<App> = emptyList()
    private var weather: HomeInfo.Weather? = null
    private var agendaLines: List<String> = emptyList()
    private var drawerOpen = false

    private val tick = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: android.content.Context, i: Intent) {
            updateClock()
            if (i.action == Intent.ACTION_TIME_TICK && java.util.Calendar.getInstance().get(java.util.Calendar.MINUTE) % 15 == 0) renderWidgets()
        }
    }

    private val gestures by lazy {
        GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
                val dy = e2.rawY - (e1?.rawY ?: e2.rawY)
                val dx = e2.rawX - (e1?.rawX ?: e2.rawX)
                if (abs(dy) < abs(dx) || abs(vy) < 600) return false
                if (!drawerOpen && dy < -dp(60) && bodyScrolls.getOrNull(page)?.canScrollVertically(1) != true) { openDrawer(); return true }
                if (drawerOpen && dy > dp(60) && !drawerScroll.canScrollVertically(-1)) { closeDrawer(); return true }
                return false
            }
        })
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

        val frame = FrameLayout(this)
        frame.addView(buildHome())
        frame.addView(buildDrawer())
        setContentView(frame)
    }

    // ---------- Pantalla principal ----------

    private fun buildHome(): View {
        val home = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(48), dp(16), dp(20))
            // Sombra suave arriba y abajo para que se lea todo sobre cualquier fondo.
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0x55000000, 0x10000000, 0x10000000, 0x66000000),
            )
        }
        clock = TextView(this).apply {
            textSize = 56f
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
        home.addView(clock)
        home.addView(dateView)
        // Barra de búsqueda de Google (abre el navegador en Google).
        home.addView(TextView(this).apply {
            text = "🔍  Buscar en Google"
            textSize = 16f
            setTextColor(android.graphics.Color.parseColor("#5F6368"))
            setPadding(dp(20), dp(14), dp(20), dp(14))
            background = Ui.rounded("#F2FFFFFF", dp(28).toFloat())
            elevation = dp(3).toFloat()
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(16); bottomMargin = dp(12) }
            setOnClickListener { openGoogle() }
        })
        widgets = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        pager = object : android.widget.HorizontalScrollView(this) {
            private var flung = false
            override fun fling(velocityX: Int) {
                flung = true
                goToPage(page + if (velocityX > 0) 1 else -1)
            }
            override fun onTouchEvent(ev: MotionEvent): Boolean {
                val r = super.onTouchEvent(ev)
                if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) {
                    if (!flung) goToPage(Math.round(scrollX.toFloat() / pageWidth().coerceAtLeast(1)))
                    flung = false
                }
                return r
            }
        }.apply {
            isHorizontalScrollBarEnabled = false
            isFillViewport = true
            addView(widgets, android.view.ViewGroup.LayoutParams(android.view.ViewGroup.LayoutParams.WRAP_CONTENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(150))
        }
        home.addView(pager)
        dots = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, dp(4))
        }
        home.addView(dots)
        // Espacio libre (se ve el fondo de pantalla) y abajo las apps que más usas, como en un teléfono normal.
        home.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(1, 0, 1f) })
        frequent = GridLayout(this).apply { columnCount = 4 }
        home.addView(frequent)
        dock = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, 0)
        }
        home.addView(dock)
        home.addView(TextView(this).apply {
            text = "︿\nApps"
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(android.graphics.Color.WHITE)
            setShadowLayer(6f, 0f, 1f, 0xAA000000.toInt())
            setPadding(0, dp(4), 0, 0)
            setOnClickListener { openDrawer() }
        })
        return home
    }

    private fun pageWidth() = resources.displayMetrics.widthPixels - dp(32)

    private fun goToPage(p: Int, smooth: Boolean = true) {
        val n = widgets.childCount
        page = if (n == 0) 0 else p.coerceIn(0, n - 1)
        if (smooth) pager.smoothScrollTo(page * pageWidth(), 0) else pager.scrollTo(page * pageWidth(), 0)
        renderDots()
    }

    private fun renderDots() {
        dots.removeAllViews()
        val n = widgets.childCount
        if (n < 2) return
        for (i in 0 until n) dots.addView(View(this).apply {
            background = Ui.rounded(if (i == page) "#FFFFFFFF" else "#66FFFFFF", dp(4).toFloat())
            layoutParams = LinearLayout.LayoutParams(if (i == page) dp(18) else dp(7), dp(7)).apply { setMargins(dp(3), 0, dp(3), 0) }
            setOnClickListener { goToPage(i) }
        })
    }

    /** Una página con un widget grande (como las pantallas de un teléfono normal). */
    private fun widget(emoji: String, title: String, body: String, onClick: (() -> Unit)? = null, action: Pair<String, () -> Unit>? = null): View {
        val pageView = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(pageWidth(), LinearLayout.LayoutParams.MATCH_PARENT)
            setPadding(dp(4), 0, dp(4), 0)
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = Ui.rounded("#59000000", dp(20).toFloat())
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
            if (onClick != null) setOnClickListener { onClick() }
        }
        pageView.addView(box)
        val head = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        head.addView(TextView(this).apply {
            text = "$emoji  $title"
            textSize = 13f
            setTextColor(0xCCFFFFFF.toInt())
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        if (action != null) head.addView(TextView(this).apply {
            text = action.first
            textSize = 13f
            setTextColor(android.graphics.Color.WHITE)
            setPadding(dp(12), dp(4), dp(12), dp(4))
            background = Ui.rounded("#33FFFFFF", dp(14).toFloat())
            setOnClickListener { action.second() }
        })
        box.addView(head)
        val bodyScroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            addView(TextView(this@LauncherActivity).apply {
                text = body
                textSize = 15f
                setTextColor(android.graphics.Color.WHITE)
                setLineSpacing(0f, 1.15f)
                setPadding(0, dp(6), 0, 0)
                if (onClick != null) setOnClickListener { onClick() }
            })
        }
        bodyScrolls.add(bodyScroll)
        box.addView(bodyScroll)
        return pageView
    }

    private fun renderWidgets() {
        widgets.removeAllViews()
        bodyScrolls.clear()
        val w = weather

        // Clima
        if (w != null) {
            val adv = HomeInfo.weatherAdvice(w)
            widgets.addView(widget(w.emoji, "Clima", "${w.temp}°  ${w.text}   ·   máx ${w.max}° / mín ${w.min}°" +
                "\nLluvia: ${w.rain}%" + (if (adv != null) "\n$adv" else "")))
        } else if (!hasLocationPermission()) {
            widgets.addView(widget("🌤️", "Clima", "Toca para ver el clima y si va a llover. Solo se usa tu zona aproximada.",
                onClick = { askLocation() }))
        }

        // Agua
        val goal = HomeInfo.glassesGoal(this, w)
        val drunk = HomeInfo.glasses(this)
        val drops = (1..goal).joinToString("") { if (it <= drunk) "💧" else "○" }
        widgets.addView(widget("💧", "Agua de hoy",
            (if (drunk >= goal) "¡Meta cumplida! $drunk de $goal vasos." else "$drunk de $goal vasos (250 ml)") + "\n$drops",
            action = "+ 1 vaso" to { HomeInfo.addGlass(this); renderWidgets() }))

        // Consejo de alimentación según la hora
        if (NutritionTips.enabledOnHome(this)) {
            val tip = NutritionTips.now(this, w?.temp?.toDouble(), w?.let { it.rain >= 50 })
            widgets.addView(widget(tip.emoji, tip.title, tip.text,
                onClick = { showTip(tip) },
                action = (if (voiceOn) "🔊" else "🔇") to {
                    voiceOn = !voiceOn
                    if (voiceOn) { HomeInfo.scheduleVoice(this); HomeVoice.say(this, HomeInfo.weatherSpeech(weather) + tip.speech) }
                    else HomeVoice.stop()
                    Toast.makeText(this, if (voiceOn) "Voz a las 10:00, 12:30 y 16:00" else "Voz apagada", Toast.LENGTH_SHORT).show()
                    renderWidgets()
                }))
        }

        // Agenda resumida
        if (prefs.agendaEnabled) {
            widgets.addView(widget("📅", "Agenda de hoy",
                if (agendaLines.isEmpty()) "Nada más en tu agenda hoy." else agendaLines.joinToString("\n"),
                onClick = { startActivity(Intent(this, MainActivity::class.java)) }))
        }
        pager.post { goToPage(page, smooth = false) }
    }

    /** Al tocar el consejo: la receta completa (o la pantalla de Alimentación). */
    private fun showTip(tip: NutritionTips.Tip) {
        val r = tip.recipe
        if (r == null) { startActivity(Intent(this, NutritionActivity::class.java)); return }
        val msg = "⏱ ${r.minutes} min\n\nIngredientes\n" + r.ingredients.joinToString("\n") { "• $it" } +
            "\n\nPreparación\n" + r.steps.mapIndexed { i, s -> "${i + 1}. $s" }.joinToString("\n")
        AlertDialog.Builder(this)
            .setTitle("${r.emoji} ${r.name}")
            .setMessage(msg)
            .setPositiveButton("Listo", null)
            .setNeutralButton("Alimentación") { _, _ -> startActivity(Intent(this, NutritionActivity::class.java)) }
            .show()
    }

    // ---------- Clima y ubicación aproximada ----------

    private fun hasLocationPermission() =
        checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun askLocation() {
        if (hasLocationPermission()) { refreshLocation(); return }
        requestPermissions(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION), REQ_LOCATION)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_LOCATION && hasLocationPermission()) refreshLocation()
    }

    @Suppress("MissingPermission", "DEPRECATION")
    private fun refreshLocation() {
        if (!hasLocationPermission()) return
        val lm = getSystemService(LocationManager::class.java) ?: return
        val last = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER, LocationManager.GPS_PROVIDER)
            .mapNotNull { try { lm.getLastKnownLocation(it) } catch (_: Exception) { null } }
            .maxByOrNull { it.time }
        if (last != null) { gotLocation(last); return }
        try {
            if (Build.VERSION.SDK_INT >= 30) lm.getCurrentLocation(LocationManager.NETWORK_PROVIDER, null, mainExecutor) { it?.let(::gotLocation) }
            else lm.requestSingleUpdate(LocationManager.NETWORK_PROVIDER, { gotLocation(it) }, mainLooper)
        } catch (_: Exception) {}
    }

    private fun gotLocation(l: Location) {
        HomeInfo.saveLocation(this, l.latitude, l.longitude)
        Thread {
            val w = HomeInfo.fetchWeather(this)
            if (w != null) runOnUiThread { weather = w; renderWidgets() }
        }.start()
    }

    // ---------- Cajón de apps ----------

    private fun buildDrawer(): View {
        drawer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(44), dp(16), dp(16))
            setBackgroundColor(0xE6121816.toInt())
            visibility = View.GONE
            isClickable = true
        }
        drawer.addView(TextView(this).apply {
            text = "﹀"
            textSize = 16f
            gravity = Gravity.CENTER
            setTextColor(android.graphics.Color.WHITE)
            setPadding(0, 0, 0, dp(8))
            setOnClickListener { closeDrawer() }
        })
        search = EditText(this).apply {
            hint = "Buscar apps"
            textSize = 15f
            setSingleLine()
            setTextColor(android.graphics.Color.WHITE)
            setHintTextColor(0x99FFFFFF.toInt())
            setPadding(dp(18), dp(12), dp(18), dp(12))
            background = Ui.rounded("#26FFFFFF", dp(24).toFloat())
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) = renderGrid()
            })
        }
        drawer.addView(search)
        grid = GridLayout(this).apply { columnCount = 4; setPadding(0, dp(10), 0, 0) }
        drawerScroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            addView(grid)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        drawer.addView(drawerScroll)
        return drawer
    }

    private fun openDrawer() {
        if (drawerOpen) return
        drawerOpen = true
        drawer.visibility = View.VISIBLE
        drawer.translationY = resources.displayMetrics.heightPixels.toFloat()
        drawer.animate().translationY(0f).setDuration(220).start()
    }

    private fun closeDrawer(animate: Boolean = true) {
        if (!drawerOpen) return
        drawerOpen = false
        search.setText("")
        getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(search.windowToken, 0)
        drawerScroll.scrollTo(0, 0)
        if (!animate) { drawer.visibility = View.GONE; return }
        drawer.animate().translationY(resources.displayMetrics.heightPixels.toFloat()).setDuration(200)
            .withEndAction { if (!drawerOpen) drawer.visibility = View.GONE }.start()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        gestures.onTouchEvent(ev)
        return super.dispatchTouchEvent(ev)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Botón de inicio estando ya aquí: cierra el cajón como en un teléfono normal.
        closeDrawer()
        goToPage(0)
    }

    @Deprecated("API de Activity")
    override fun onBackPressed() { if (drawerOpen) closeDrawer() /* es la pantalla de inicio: atrás no hace nada más */ }

    // ---------- Ciclo de vida ----------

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
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(tick, f, RECEIVER_NOT_EXPORTED) else registerReceiver(tick, f)
        updateClock()
    }

    override fun onStop() {
        try { unregisterReceiver(tick) } catch (_: Exception) {}
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        updateClock()
        HomeInfo.scheduleVoice(this)
        weather = HomeInfo.cachedWeather(this)
        renderWidgets()
        if (hasLocationPermission() && !HomeInfo.weatherIsFresh(this)) {
            if (HomeInfo.hasLocation(this)) Thread {
                val w = HomeInfo.fetchWeather(this)
                if (w != null) runOnUiThread { weather = w; renderWidgets() }
            }.start()
            refreshLocation()
        }
        Thread {
            val lines = if (prefs.agendaEnabled) loadAgenda() else emptyList()
            val list = loadApps()
            val freq = mostUsed(list)
            runOnUiThread { agendaLines = lines; apps = list; frequentPkgs = freq; renderWidgets(); renderGrid(); renderDock() }
        }.start()
        if (apps.isNotEmpty()) { renderGrid(); renderDock() }
        // Si Android nos devolvió al inicio justo después de tocar una app, decirlo en vez de quedarse callado.
        val last = lastLaunchPkg
        if (last != null && System.currentTimeMillis() - lastLaunchAt < 2_500) {
            val name = apps.firstOrNull { it.pkg == last }?.label ?: last
            val why = blockReason(last)
            Toast.makeText(this, if (why != null) "$name: $why" else "El teléfono no dejó abrir $name. Intenta de nuevo.", Toast.LENGTH_LONG).show()
        }
        lastLaunchPkg = null
    }

    override fun onDestroy() {
        HomeVoice.stop()
        super.onDestroy()
    }

    private fun loadAgenda(): List<String> {
        val now = System.currentTimeMillis()
        val fmt = DateFormat.getTimeFormat(this)
        return Agenda.today(this).filter { it.end > now }.take(3).map {
            (if (it.begin <= now) "▶ Ahora: " else fmt.format(Date(it.begin)) + "  ") + it.title
        }
    }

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

    private fun appCell(app: App, width: Int, showLabel: Boolean = true): View {
        val reason = blockReason(app.pkg)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(4), dp(8), dp(4), dp(8))
        }
        val frame = FrameLayout(this)
        frame.addView(ImageView(this).apply {
            setImageDrawable(app.icon.constantState?.newDrawable()?.mutate() ?: app.icon)
            layoutParams = FrameLayout.LayoutParams(dp(52), dp(52))
            if (reason != null) {
                colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
                imageAlpha = 80
            }
        })
        if (reason != null) frame.addView(TextView(this).apply {
            text = "🔒"
            textSize = 16f
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.END)
        })
        box.addView(frame)
        if (showLabel) box.addView(TextView(this).apply {
            text = app.label
            textSize = 12f
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            gravity = Gravity.CENTER
            setTextColor(if (reason != null) 0x99FFFFFF.toInt() else android.graphics.Color.WHITE)
            setShadowLayer(6f, 0f, 1f, 0xAA000000.toInt())
            setPadding(0, dp(4), 0, 0)
        })
        box.layoutParams = LinearLayout.LayoutParams(width, LinearLayout.LayoutParams.WRAP_CONTENT)
        box.setOnClickListener { open(app) }
        return box
    }

    private fun renderGrid() {
        grid.removeAllViews()
        val cell = (resources.displayMetrics.widthPixels - dp(32)) / 4
        val q = search.text.toString().trim().lowercase()
        for (app in apps.filter { q.isEmpty() || it.label.lowercase().contains(q) }) {
            val v = appCell(app, cell)
            v.layoutParams = GridLayout.LayoutParams().apply { width = cell }
            grid.addView(v)
        }
    }

    /** Fila fija abajo: teléfono, mensajes, navegador y cámara del propio teléfono. */
    private fun renderDock() {
        dock.removeAllViews()
        val pm = packageManager
        fun pkgFor(i: Intent): String? = try {
            pm.resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName?.takeIf { it != "android" }
        } catch (_: Exception) { null }
        val wanted = listOfNotNull(
            pkgFor(Intent(Intent.ACTION_DIAL)),
            android.provider.Telephony.Sms.getDefaultSmsPackage(this),
            pkgFor(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://www.google.com"))),
            pkgFor(Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)),
        ).distinct()
        val cell = (resources.displayMetrics.widthPixels - dp(32)) / 4
        wanted.mapNotNull { p -> apps.firstOrNull { it.pkg == p } }.forEach { dock.addView(appCell(it, cell, showLabel = false)) }

        // Apps más usadas (8, sin repetir las de la fila fija).
        frequent.removeAllViews()
        frequentPkgs.filter { it !in wanted }.take(8).mapNotNull { p -> apps.firstOrNull { it.pkg == p } }.forEach {
            val v = appCell(it, cell)
            v.layoutParams = GridLayout.LayoutParams().apply { width = cell }
            frequent.addView(v)
        }
    }

    /** Apps que más usaste en los últimos 7 días (necesita el permiso de uso, que ya pide Uso del tiempo). */
    private fun mostUsed(list: List<App>): List<String> {
        val fallback = listOf("com.whatsapp", "com.whatsapp.w4b", "com.google.android.youtube", "com.google.android.gm",
            "com.google.android.apps.maps", "com.google.android.calendar", "com.android.chrome", "com.brave.browser")
        val launchable = list.map { it.pkg }.toSet() - packageName
        val used = try {
            val usm = getSystemService(android.app.usage.UsageStatsManager::class.java)
            val now = System.currentTimeMillis()
            usm.queryAndAggregateUsageStats(now - 7 * 86_400_000L, now)
                .filter { it.key in launchable && it.value.totalTimeInForeground > 60_000 }
                .entries.sortedByDescending { it.value.totalTimeInForeground }.map { it.key }
        } catch (_: Exception) { emptyList() }
        return (used + fallback.filter { it in launchable }).distinct()
    }

    private fun open(app: App) {
        val reason = blockReason(app.pkg)
        if (reason != null) {
            startActivity(Intent(this, BlockedActivity::class.java)
                .putExtra(BlockedActivity.EXTRA_REASON, reason)
                .putExtra(BlockedActivity.EXTRA_APP, app.label))
            return
        }
        lastLaunchPkg = app.pkg
        lastLaunchAt = System.currentTimeMillis()
        // Método oficial de Android para pantallas de inicio (ColorOS lo respeta mejor que un intent normal).
        val opened = try {
            getSystemService(android.content.pm.LauncherApps::class.java).startMainActivity(
                android.content.ComponentName(app.pkg, app.activity), android.os.Process.myUserHandle(), null, null)
            true
        } catch (_: Exception) {
            try {
                val i = packageManager.getLaunchIntentForPackage(app.pkg)
                    ?: Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setClassName(app.pkg, app.activity)
                startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED))
                true
            } catch (_: Exception) { false }
        }
        if (opened) closeDrawer(animate = false)
        else { lastLaunchPkg = null; Toast.makeText(this, "No se pudo abrir ${app.label}", Toast.LENGTH_SHORT).show() }
    }

    private fun openGoogle() {
        val web = Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://www.google.com/"))
        val tries = if (Usage.isResearchMode(prefs)) listOf(web)
        else listOf(Intent(Intent.ACTION_WEB_SEARCH).setPackage("com.google.android.googlequicksearchbox"), web)
        for (i in tries) {
            try { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return } catch (_: Exception) {}
        }
    }

    companion object {
        const val REQ_HOME = 7301
        const val REQ_LOCATION = 7302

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
