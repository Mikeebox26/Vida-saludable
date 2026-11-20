package com.vidasaludable.app

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Guardián: mira lo que hay en pantalla (solo en el teléfono, no envía nada) para
 *  1) cerrar pestañas de incógnito / privadas en los navegadores,
 *  2) salir de páginas cuya dirección tenga dominios o palabras prohibidas,
 *  3) impedir que se apague la protección desde Ajustes sin el PIN,
 *  4) controlar el tiempo por app y activar el modo investigación.
 * De bancos y otras apps solo usa el nombre de la app que está abierta, nunca su contenido.
 */
class GuardAccessibilityService : AccessibilityService() {

    private lateinit var prefs: Prefs
    private var lastScan = 0L
    private var lastAction = 0L

    private var games: Set<String> = emptySet()
    private var browsers: Set<String> = emptySet()
    private var watched: Set<String> = emptySet()
    private var currentPkg: String? = null
    private val lastTimeCheck = HashMap<String, Long>()
    private val handler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            currentPkg?.let { if (prefs.limits.containsKey(it) || Usage.isResearchMode(prefs)) checkTime(it, force = true) }
            handler.postDelayed(this, 30_000)
        }
    }

    private val packagesChanged = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = refreshScope()
    }

    override fun onServiceConnected() {
        prefs = Prefs(this)
        running = true
        refreshScope()
        registerReceiver(packagesChanged, IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addDataScheme("package")
        })
        ensureFilter()
        instance = this
        handler.postDelayed(ticker, 30_000)
    }

    /**
     * Le dice a Android qué apps nos entrega: navegadores, juegos y Ajustes. Si hay límites de tiempo,
     * necesitamos saber qué app está abierta en general (solo su nombre).
     */
    fun refreshScope() {
        try {
            games = Scope.games(this)
            browsers = Scope.browsers(this)
            watched = Scope.watched(this)
            val info = serviceInfo ?: return
            info.packageNames = if (prefs.limits.isEmpty() && !Usage.isResearchMode(prefs)) watched.toTypedArray() else null
            serviceInfo = info
        } catch (_: Exception) {}
    }

    override fun onDestroy() {
        instance = null
        handler.removeCallbacks(ticker)
        running = false
        try { unregisterReceiver(packagesChanged) } catch (_: Exception) {}
        super.onDestroy()
    }

    override fun onInterrupt() {}

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName) return

        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            ensureFilter()
            currentPkg = pkg
            if (checkTime(pkg, force = false)) return
        }

        // Del resto de apps (bancos, mensajes…) solo usamos el nombre de arriba: nunca su contenido.
        if (Scope.isFinance(pkg)) return
        if (pkg !in watched && !isSettingsLike(pkg)) return

        // Apps que solo sirven para navegar en privado: se bloquean completas.
        if (pkg in PRIVATE_ONLY_APPS) {
            block("Esta app solo navega en modo privado.", goHome = true)
            return
        }

        // Clic en "Nueva pestaña de incógnito" u opciones parecidas.
        if (event.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED && pkg !in games && !isSettingsLike(pkg)) {
            val clicked = (event.text.joinToString(" ") + " " + (event.contentDescription ?: "")).lowercase()
            if (INCOGNITO_CLICK_PHRASES.any { clicked.contains(it) }) {
                block("El modo incógnito está bloqueado.", goHome = false)
                return
            }
        }

        // Evitar revisar la pantalla demasiadas veces por segundo.
        val now = SystemClock.uptimeMillis()
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && now - lastScan < 350) return
        lastScan = now

        val root = rootInActiveWindow ?: return
        try {
            when {
                isSettingsLike(pkg) -> if ((prefs.isLocked || protectFilter()) && !updating()) checkSettings(pkg, root)
                pkg in games -> checkGame(root)
                pkg in browsers || pkg in BROWSERS -> checkBrowser(root)
            }
        } finally {
            @Suppress("DEPRECATION") root.recycle()
        }
    }

    private fun checkBrowser(root: AccessibilityNodeInfo) {
        var incognito = false
        var url: String? = null
        walk(root, 0) { node ->
            val id = node.viewIdResourceName?.lowercase() ?: ""
            if (INCOGNITO_IDS.any { id.contains(it) }) incognito = true
            val txt = ((node.text ?: "").toString() + " " + (node.contentDescription ?: "")).lowercase()
            if (txt.isNotBlank() && INCOGNITO_SCREEN_PHRASES.any { txt.contains(it) }) incognito = true
            if (url == null && URL_BAR_IDS.any { id.endsWith(it) }) url = node.text?.toString()
            !incognito
        }
        if (incognito) {
            block("El modo incógnito está bloqueado.", goHome = false)
            return
        }
        val u = url
        if (u != null && u.length > 3 && Blocklist.isBlockedUrl(u, prefs.keywords)) {
            block("Esta página está bloqueada.", goHome = false)
            return
        }
        if (u != null && Usage.isResearchMode(prefs)) {
            val host = u.lowercase().substringAfter("://").substringBefore('/').substringBefore('?')
            if (host.contains('.') && Blocklist.isEntertainment(host)) {
                block("Modo investigación: el navegador es solo para estudiar e investigar hoy.", goHome = false)
            }
        }
    }

    /** En juegos: si aparece un anuncio con palabras sexuales, se sale de él. */
    private fun checkGame(root: AccessibilityNodeInfo) {
        val words = AD_KEYWORDS + prefs.keywords
        var hit = false
        walk(root, 0) { node ->
            val txt = ((node.text ?: "").toString() + " " + (node.contentDescription ?: "")).lowercase()
            if (txt.length > 2 && words.any { txt.contains(it) }) hit = true
            !hit
        }
        if (hit) block("Anuncio inapropiado bloqueado.", goHome = false)
    }

    /** El filtro de adultos solo se apaga con PIN: protegido siempre que haya PIN y no esté en pausa. */
    private fun protectFilter() = prefs.filterEnabled && prefs.needsPin

    private fun checkSettings(pkg: String, root: AccessibilityNodeInfo) {
        // Ventana de Android para desconectar la VPN (la del aviso "conectado a VPN").
        if (pkg == "com.android.vpndialogs") {
            if (FilterVpnService.running && protectFilter()) {
                block("El filtro solo se puede apagar desde Vida Saludable con tu PIN.", goHome = true)
            }
            return
        }
        var touchesUs = false
        var dangerous = false
        var vpn = false
        walk(root, 0) { node ->
            val txt = ((node.text ?: "").toString() + " " + (node.contentDescription ?: "")).lowercase()
            if (txt.contains("vida saludable")) touchesUs = true
            if (SETTINGS_DANGER_PHRASES.any { txt.contains(it) }) dangerous = true
            if (txt.contains("vpn") || txt.contains("dns privado") || txt.contains("private dns")) vpn = true
            true
        }
        val hit = if (prefs.isLocked) touchesUs || dangerous else (touchesUs && vpn) || (vpn && dangerous)
        if (hit) {
            block("La protección está bloqueada. Para cambiarla, abre Vida Saludable y usa tu PIN.", goHome = true)
        }
    }

    /**
     * Control de tiempo. Devuelve true si bloqueó la app.
     * Si una app pasa su límite diario, se activa el modo investigación hasta medianoche.
     */
    private fun checkTime(pkg: String, force: Boolean): Boolean {
        if (pkg == packageName || pkg == "com.android.systemui") return false
        if (Usage.isResearchMode(prefs)) {
            if (!Usage.allowedDuringResearch(this, prefs, pkg)) {
                block("Modo investigación hasta medianoche: se acabó el tiempo de hoy. Solo el navegador para estudiar.", goHome = true)
                return true
            }
            return false
        }
        if (!prefs.limits.containsKey(pkg)) return false
        val now = SystemClock.uptimeMillis()
        if (!force && now - (lastTimeCheck[pkg] ?: 0L) < 15_000) return false
        lastTimeCheck[pkg] = now
        if (Usage.overLimit(this, prefs, pkg)) {
            Usage.startResearchMode(prefs, pkg)
            refreshScope()
            block("Se acabó el tiempo de ${Scope.label(this, pkg)} por hoy. Empieza el modo investigación.", goHome = true)
            return true
        }
        return false
    }

    /** Durante una actualización iniciada desde la app, se permite el instalador. */
    private fun updating() = System.currentTimeMillis() < prefs.allowInstallerUntil

    /** Recorre el árbol de la pantalla. visit devuelve false para detenerse. */
    private fun walk(node: AccessibilityNodeInfo, depth: Int, visit: (AccessibilityNodeInfo) -> Boolean): Boolean {
        if (depth > 40) return true
        if (!visit(node)) return false
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val keepGoing = walk(child, depth + 1, visit)
            @Suppress("DEPRECATION") child.recycle()
            if (!keepGoing) return false
        }
        return true
    }

    private fun block(reason: String, goHome: Boolean) {
        val now = SystemClock.uptimeMillis()
        if (now - lastAction < 1500) return
        lastAction = now
        performGlobalAction(GLOBAL_ACTION_BACK)
        if (goHome) performGlobalAction(GLOBAL_ACTION_HOME)
        startActivity(
            Intent(this, BlockedActivity::class.java)
                .putExtra(BlockedActivity.EXTRA_REASON, reason)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        )
    }

    /** Si el filtro debería estar encendido y se cayó, lo vuelve a encender. */
    private fun ensureFilter() {
        if (prefs.filterEnabled && !FilterVpnService.running) {
            try { FilterVpnService.startIfAllowed(this) } catch (_: Exception) {}
        }
    }

    private fun isSettingsLike(pkg: String) =
        pkg in Scope.SETTINGS_PACKAGES || pkg.contains("settings") || pkg.contains("packageinstaller") ||
            pkg.contains("safecenter") || pkg.contains("securitypermission") ||
            pkg == "com.google.android.permissioncontroller"

    companion object {
        @Volatile var running = false
        @Volatile var instance: GuardAccessibilityService? = null

        val BROWSERS = setOf(
            "com.android.chrome", "com.chrome.beta", "com.chrome.dev", "com.chrome.canary",
            "com.brave.browser", "com.brave.browser_beta", "com.brave.browser_nightly",
            "org.mozilla.firefox", "org.mozilla.firefox_beta", "com.microsoft.emmx",
            "com.sec.android.app.sbrowser", "com.opera.browser", "com.opera.mini.native",
            "com.opera.gx", "com.heytap.browser", "com.coloros.browser", "com.android.browser",
            "com.kiwibrowser.browser", "com.vivaldi.browser", "com.duckduckgo.mobile.android",
            "com.UCMobile.intl", "com.mi.globalbrowser",
        )

        val PRIVATE_ONLY_APPS = setOf(
            "org.mozilla.focus", "org.mozilla.klar", "org.torproject.torbrowser",
            "org.torproject.torbrowser_alpha", "info.guardianproject.orfox",
        )

        // Textos de los botones que abren una pestaña privada (inglés y español).
        val INCOGNITO_CLICK_PHRASES = listOf(
            "new incognito tab", "nueva pestaña de incógnito", "nueva pestaña incógnito",
            "incognito tabs", "pestañas de incógnito", "new private tab", "nueva pestaña privada",
            "private tab with tor", "pestaña privada con tor", "new private window",
            "nueva ventana privada", "inprivate", "secret mode", "modo secreto",
            "private browsing", "navegación privada", "pestañas privadas", "private tabs",
        )

        // Textos que aparecen en pantalla cuando ya estás en incógnito / privado.
        val INCOGNITO_SCREEN_PHRASES = listOf(
            "you've gone incognito", "you’ve gone incognito", "has entrado en modo incógnito",
            "estás en modo incógnito", "navegas de incógnito", "navegando de incógnito",
            "this is a private tab", "esta es una pestaña privada", "private window with tor",
            "ventana privada con tor", "you're browsing privately", "estás navegando en privado",
            "navegación inprivate", "inprivate browsing", "you're in secret mode",
        )

        val INCOGNITO_IDS = listOf("incognito_badge", "new_tab_incognito", "incognito_ntp", "incognito_description")

        val URL_BAR_IDS = listOf(
            ":id/url_bar", ":id/url_field", ":id/location_bar_edit_text", ":id/search_box_text",
            ":id/mozac_browser_toolbar_url_view", ":id/url", ":id/omnibarTextInput",
            ":id/location_bar", ":id/address_bar_edit_text",
        )

        // Frases típicas de anuncios sexuales dentro de juegos.
        val AD_KEYWORDS = listOf(
            "hot singles", "solteras cerca", "chicas solteras", "mujeres solteras", "citas calientes",
            "chicas calientes", "sexy", "desnud", "nude", "18+", "xxx", "porn", "onlyfans", "hentai",
            "milf", "nsfw", "camgirl", "webcam girls", "adult dating", "citas para adultos",
        )

        // Ajustes que sirven para apagar la protección.
        val SETTINGS_DANGER_PHRASES = listOf(
            "dns privado", "private dns", "administrador del dispositivo", "device admin",
            "apps de administración", "device admin apps",
        )
    }
}
