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
    private var tickCount = 0
    private val ticker = object : Runnable {
        override fun run() {
            val research = Usage.isResearchMode(prefs)
            if (!research) allowedCache.clear()
            tickCount++
            // En modo investigación se revisa cada 3 s; los límites, cada 30 s.
            currentPkg?.let {
                if (research) checkTime(it, force = true)
                else if (tickCount % 10 == 0 && prefs.limits.containsKey(it)) checkTime(it, force = true)
            }
            syncOwner(force = false)
            val t = SystemClock.uptimeMillis()
            if (tickCount % 200 == 0) Thread { try { Commitment.check(this@GuardAccessibilityService) } catch (_: Exception) {} }.start()
            if (t - lastAgendaSchedule > 10 * 60_000) {
                lastAgendaSchedule = t
                Thread { try { Agenda.scheduleNext(this@GuardAccessibilityService) } catch (_: Exception) {} }.start()
            }
            handler.postDelayed(this, 3_000)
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

    /** Vuelve a aplicar todo desde cero: qué apps mira, caché, control total y agenda. */
    fun restart() {
        allowedCache.clear()
        lastTimeCheck.clear()
        lastAction = 0
        lastOwnerResearch = null
        currentPkg = null
        refreshScope()
        syncOwner(force = true)
        Thread { try { Agenda.scheduleNext(this) } catch (_: Exception) {} }.start()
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
            info.packageNames = if (prefs.limits.isEmpty() && !Usage.isResearchMode(prefs) && !prefs.agendaEnabled) watched.toTypedArray() else null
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
        if (pkg == packageName) {
            if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) currentPkg = pkg
            return
        }

        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            ensureFilter()
            currentPkg = pkg
            if (holdEventAlarm(pkg)) return
            if (checkTime(pkg, force = false)) return
        }

        // Apps de préstamos rápidos ("gota a gota" digital) y de citas: bloqueadas completas.
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            if (isLoanApp(pkg)) {
                block("Las apps de préstamos rápidos están bloqueadas.", goHome = true, pkg = pkg)
                return
            }
            if (isDatingApp(pkg)) {
                block("Las apps de citas y \"chat de amor\" están bloqueadas.", goHome = true, pkg = pkg)
                return
            }
        }

        // Del resto de apps (bancos, mensajes…) solo usamos el nombre de arriba: nunca su contenido.
        if (Scope.isFinance(pkg)) return
        if (pkg !in watched && !isSettingsLike(pkg)) return

        // Apps que solo sirven para navegar en privado: se bloquean completas.
        if (pkg in PRIVATE_ONLY_APPS) {
            block("Esta app solo navega en modo privado.", goHome = true, pkg = pkg)
            return
        }

        // Apps de "chat de amor", citas y videochat con desconocidos: se bloquean completas.
        if (isDatingApp(pkg)) {
            block("Las apps de citas y \"chat de amor\" están bloqueadas.", goHome = true, pkg = pkg)
            return
        }

        // Clic en "Nueva pestaña de incógnito" u opciones parecidas.
        if (event.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED && pkg !in games && !isSettingsLike(pkg)) {
            val clicked = (event.text.joinToString(" ") + " " + (event.contentDescription ?: "")).lowercase()
            if (Commitment.active(prefs) && INCOGNITO_CLICK_PHRASES.any { clicked.contains(it) }) {
                block("El modo incógnito está bloqueado.", goHome = false)
                return
            }
        }

        // Evitar revisar la pantalla demasiadas veces por segundo.
        val now = SystemClock.uptimeMillis()
        val minGap = if (pkg in SOCIAL_APPS) 700 else 350
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && now - lastScan < minGap) return
        lastScan = now

        val root = rootInActiveWindow ?: return
        try {
            when {
                isSettingsLike(pkg) -> if ((prefs.isLocked || protectFilter()) && !updating()) checkSettings(pkg, root)
                pkg in games -> checkGame(root)
                pkg in SOCIAL_APPS -> checkSocialAds(root)
                pkg in browsers || pkg in BROWSERS -> checkBrowser(root)
            }
        } finally {
            @Suppress("DEPRECATION") root.recycle()
        }
    }

    private fun checkBrowser(root: AccessibilityNodeInfo) {
        val watchIncognito = Commitment.active(prefs)
        var incognito = false
        var url: String? = null
        walk(root, 0) { node ->
            val id = node.viewIdResourceName?.lowercase() ?: ""
            if (watchIncognito && INCOGNITO_IDS.any { id.contains(it) }) incognito = true
            val txt = ((node.text ?: "").toString() + " " + (node.contentDescription ?: "")).lowercase()
            if (watchIncognito && txt.isNotBlank() && INCOGNITO_SCREEN_PHRASES.any { txt.contains(it) }) incognito = true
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
            val allowed = allowedCache.getOrPut(pkg) { Usage.allowedDuringResearch(this, prefs, pkg) }
            if (!allowed) {
                block("Modo investigación hasta medianoche: se acabó el tiempo de hoy. Solo el navegador para estudiar.", goHome = true, pkg = pkg)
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
            syncOwner(force = true)
            block("Se acabó el tiempo de ${Scope.label(this, pkg)} por hoy. Empieza el modo investigación.", goHome = true, pkg = pkg)
            return true
        }
        return false
    }

    /** Mientras una alarma de la agenda espera el check, cualquier otra app devuelve a la alarma. */
    private fun holdEventAlarm(pkg: String): Boolean {
        if (prefs.activeEvent == null) return false
        if (System.currentTimeMillis() - prefs.activeEventSince > 2 * 3_600_000L) { prefs.activeEvent = null; return false }
        if (pkg == "com.android.systemui") return false
        val phone = setOf("com.android.phone", "com.android.server.telecom", "com.android.incallui", "com.google.android.dialer",
            "com.android.dialer", "com.oplus.dialer", "com.coloros.dialer", "com.oplus.incallui")
        if (pkg in phone) return false
        startActivity(EventAlarmActivity.intent(this))
        return true
    }

    private var lastAgendaSchedule = 0L

    private val allowedCache = HashMap<String, Boolean>()

    private var lastOwnerSync = 0L
    private var lastOwnerResearch: Boolean? = null

    /** Con control total: pausa o reactiva apps cuando cambia el modo investigación (y cada 10 min). */
    private fun syncOwner(force: Boolean) {
        val research = Usage.isResearchMode(prefs)
        val now = SystemClock.uptimeMillis()
        if (!force && research == lastOwnerResearch && now - lastOwnerSync < 10 * 60_000) return
        lastOwnerResearch = research
        lastOwnerSync = now
        Thread { try { Owner.sync(this) } catch (_: Exception) {} }.start()
    }

    private var lastAdHandled = 0L

    /**
     * YouTube, Facebook, Instagram, TikTok: si en pantalla hay un anuncio ("Patrocinado", "Publicidad"…)
     * con texto sugestivo (chat de amor, chicas solteras, citas…), lo salta. Primero intenta el botón
     * "Saltar"; si no hay, pasa al siguiente contenido; si el anuncio sigue ahí, sale de la pantalla.
     */
    private fun checkSocialAds(root: AccessibilityNodeInfo) {
        var ad = false
        var suggestive = false
        var skip: AccessibilityNodeInfo? = null
        var scrollable: AccessibilityNodeInfo? = null
        val userWords = prefs.keywords
        walk(root, 0) { node ->
            val txt = ((node.text ?: "").toString() + " " + (node.contentDescription ?: "")).lowercase().trim()
            val id = node.viewIdResourceName?.lowercase() ?: ""
            if (txt.isNotEmpty()) {
                if (AD_MARKERS.any { txt == it || txt.startsWith("$it ") || txt.startsWith("$it·") || txt.contains(" · $it") }) ad = true
                if (SUGGESTIVE_AD.containsMatchIn(txt) || AGGRESSIVE_AD.containsMatchIn(txt) || userWords.any { txt.contains(it) }) suggestive = true
                if (skip == null && SKIP_PHRASES.any { txt.startsWith(it) }) {
                    @Suppress("DEPRECATION")
                    skip = AccessibilityNodeInfo.obtain(clickableSelfOrParent(node) ?: node)
                }
            }
            if (id.contains("skip_ad") || id.contains("ad_badge") || id.contains("ad_text")) ad = true
            if (scrollable == null && node.isScrollable) {
                @Suppress("DEPRECATION")
                scrollable = AccessibilityNodeInfo.obtain(node)
            }
            true
        }
        if (!(ad && suggestive)) return
        val now = SystemClock.uptimeMillis()
        if (now - lastAction < 1200) return
        lastAction = now
        val retry = now - lastAdHandled < 4000
        lastAdHandled = now
        val done = when {
            skip != null -> skip!!.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            !retry && scrollable != null -> scrollable!!.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
            else -> false
        }
        if (!done) performGlobalAction(GLOBAL_ACTION_BACK)
        android.widget.Toast.makeText(this, "🌿 Anuncio saltado", android.widget.Toast.LENGTH_SHORT).show()
    }

    private fun clickableSelfOrParent(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var n: AccessibilityNodeInfo? = node
        var depth = 0
        while (n != null && depth < 4) {
            if (n.isClickable) return n
            n = n.parent
            depth++
        }
        return null
    }

    private fun isLoanApp(pkg: String): Boolean {
        if (pkg in LOAN_APPS) return true
        val p = pkg.lowercase()
        return LOAN_HINTS.any { p.contains(it) }
    }

    private fun isDatingApp(pkg: String): Boolean {
        if (pkg in DATING_APPS) return true
        val p = pkg.lowercase()
        return DATING_HINTS.any { p.contains(it) }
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

    private fun block(reason: String, goHome: Boolean, pkg: String? = null) {
        val now = SystemClock.uptimeMillis()
        if (goHome) {
            // Apps bloqueadas: siempre se actúa, sin esperar, para que no se pueda tocar nada de ellas.
            performGlobalAction(GLOBAL_ACTION_HOME)
            showBlocked(reason, pkg)
            if (pkg != null) handler.postDelayed({ closeApp(pkg) }, 700)
            lastAction = now
            return
        }
        if (now - lastAction < 1500) return
        lastAction = now
        performGlobalAction(GLOBAL_ACTION_BACK)
        showBlocked(reason, null)
    }

    private fun showBlocked(reason: String, pkg: String?) {
        startActivity(
            Intent(this, BlockedActivity::class.java)
                .putExtra(BlockedActivity.EXTRA_REASON, reason)
                .putExtra(BlockedActivity.EXTRA_APP, pkg?.let { Scope.label(this, it) })
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        )
    }

    /** Cierra la app bloqueada en segundo plano (y con control total, la pone en pausa). */
    private fun closeApp(pkg: String) {
        try { getSystemService(android.app.ActivityManager::class.java).killBackgroundProcesses(pkg) } catch (_: Exception) {}
        if (Owner.isOwner(this)) Thread { try { Owner.sync(this) } catch (_: Exception) {} }.start()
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

        val SOCIAL_APPS = setOf(
            "com.google.android.youtube", "com.google.android.apps.youtube.music", "app.revanced.android.youtube",
            "com.facebook.katana", "com.facebook.lite", "com.instagram.android", "com.instagram.lite",
            "com.zhiliaoapp.musically", "com.ss.android.ugc.trill", "com.zhiliaoapp.musically.go",
            "com.snapchat.android", "com.twitter.android", "com.pinterest",
        )

        val DATING_APPS = setOf(
            "com.tinder", "com.bumble.app", "com.badoo.mobile", "com.p1.mobile.putong", "com.lovoo.android",
            "co.hinge.app", "com.hily.app", "com.skout.android", "com.taggedapp", "com.mico", "com.azarlive.android",
            "sg.bigo.live", "com.grindrapp.android", "com.okcupid.okcupid", "com.match.android.matchmobile",
            "com.pof.android", "com.zoosk.zoosk", "com.meetme.android", "com.myyearbook.m", "com.sgiggle.production",
            "com.mocospace.android", "com.jaumo", "ru.mamba.client", "com.happn.app", "net.lovoo.android",
            // Más recientes y con anuncios agresivos (videochat "de amor").
            "com.hinge.app", "com.chamet.android", "com.livu.app", "com.livu.live", "com.joi.live", "live.joi.app",
            "com.michat.app", "com.tumile.app", "com.hola.chat", "com.holla.app", "com.livchat.app", "com.sweetmeet.app",
            "com.paltalk.chat.android", "com.coomeet.app", "com.chatrandom.app", "com.yubo.android", "co.yellw.yellowapp",
            "enterprises.dating.boo", "com.taimi.app", "com.feeld.app", "com.pure.app", "com.kippo.app", "com.waplog.social",
            "com.camfrog.live", "com.vtrump.liveu", "com.chatous.chatous", "com.wanjing.mico",
        )

        /** Préstamos rápidos y "gota a gota" digital. Los bancos no entran aquí. */
        val LOAN_APPS = setOf(
            "com.rapicredit.app", "co.juanchotepresta", "com.lineru", "com.kredicity", "com.credifacil",
            "com.dineroya", "com.mrcash", "com.okcredito", "com.prestamosya",
        )
        val LOAN_HINTS = listOf(
            "prestamo", "presta", "loan", "lending", "credifacil", "rapicredit", "creditoya", "credito.rapido",
            "dineroya", "dinero.rapido", "cashloan", "quickcash", "kredit", "kredi",
        )

        /** Anuncios agresivos de préstamos y apps de dinero fácil. */
        val AGGRESSIVE_AD = Regex(
            "(pr[eé]stamos? (inmediato|r[aá]pido|al instante|sin|en minutos|f[aá]cil|online|en l[ií]nea)|" +
                "dinero (r[aá]pido|ya|al instante|en minutos|f[aá]cil|urgente)|cr[eé]dito (r[aá]pido|inmediato|sin|f[aá]cil|al instante)|" +
                "sin (datacr[eé]dito|historial crediticio|codeudor|papeleo)|aprobaci[oó]n (inmediata|en minutos)|" +
                "plata (ya|r[aá]pida|al instante)|instant loan|quick loan|cash (now|fast)|gana dinero (f[aá]cil|r[aá]pido|desde casa))"
        )

        /** Nombres de paquete típicos de apps de videochat "de amor". */
        val DATING_HINTS = listOf("dating", "chamet", "livu", "lovechat", "hotchat", "flirt", "holla", "meetu", "tumile")

        /** Etiquetas de anuncio en YouTube, Facebook, Instagram y TikTok. */
        val AD_MARKERS = listOf(
            "patrocinado", "sponsored", "publicidad", "anuncio", "ad", "promocionado", "promoted",
            "contenido patrocinado", "visitar anunciante", "visit advertiser", "instalar", "más información",
        )

        val SKIP_PHRASES = listOf("saltar", "omitir", "skip")

        /** Frases típicas de anuncios sexuales disimulados. Se usan solo junto a una etiqueta de anuncio. */
        val SUGGESTIVE_AD = Regex(
            "(chat de amor|chatea con chicas|chicas (cerca|solteras|calientes|hermosas|reales|lindas)|" +
                "mujeres solteras|solteras|conoce (chicas|mujeres|gente nueva)|citas (en l[ií]nea|online|calientes|para adultos)|" +
                "encuentra (pareja|novia)|novia virtual|video ?chat|videollamada con|chat en vivo|live chat|" +
                "\\bsexy\\b|\\bcaliente|\\bhot\\b|coquete|\\bflirt|\\bdating\\b|\\bsingles\\b|hookup|\\bligar\\b|\\bligue\\b|" +
                "waifu|18\\+|solo adultos|adults? only|nsfw|desnud|lencer[ií]a|onlyfans|girls? near|lonely)"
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
