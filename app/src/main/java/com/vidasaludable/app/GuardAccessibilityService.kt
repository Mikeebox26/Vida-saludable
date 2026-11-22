package com.vidasaludable.app

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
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
            currentPkg?.takeIf { it != packageName && !isKeyboard(it) }?.let {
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
        removeAdButton()
        hideAdCover()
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
        // Teclados (también el teclado seguro del PIN): nunca se bloquean ni cambian la app actual.
        if (isKeyboard(pkg)) return
        // Bancos y billeteras: nunca se lee su pantalla ni se pone nada encima. Solo se quita lo nuestro
        // y, si el modo investigación es "solo navegador", se revisa el tiempo por el nombre de la app.
        if (Scope.isFinance(pkg) && !isLoanApp(pkg) && !isDatingApp(pkg)) {
            if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                removeAdButton(); hideAdCover()
                currentPkg = pkg
                if (Usage.isResearchMode(prefs)) checkTime(pkg, force = false)
            }
            return
        }
        // Mientras Vida Saludable está en pantalla (p. ej. escribiendo el PIN), no se bloquea nada.
        if (currentPkg == packageName && rootInActiveWindow?.packageName?.toString() == packageName) return

        // Instalar o actualizar (también Vida Saludable, desde la app o desde el APK descargado):
        // la ventana del instalador de Android / ColorOS nunca se tapa. Solo desinstalar sigue protegido.
        if (INSTALLER_HINTS.any { pkg.contains(it) } && (updating() || isInstallScreen())) {
            if (overlay != null) hideOverlay(goHome = false)
            return
        }

        // Llamada entrante con la capa gris puesta: quitarla para poder contestar.
        if (overlay != null && pkg in PHONE_APPS) hideOverlay(goHome = false)

        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            if (adButton != null && pkg !in SOCIAL_APPS) removeAdButton()
            if (adCover != null && pkg !in SOCIAL_APPS) hideAdCover()
            ensureFilter()
            val previous = currentPkg
            currentPkg = pkg
            if (holdEventAlarm(pkg)) return
            if (checkTime(pkg, force = false)) return
            // Entrenar mi algoritmo: al abrir una red social se buscan los temas que quiero ver.
            if (pkg in SOCIAL_APPS && previous != pkg) maybeTrain(pkg)
        }

        // Fuera del modo investigación no se bloquea ninguna app: solo filtro de adultos, anuncios e incógnito.
        // Las apps de citas / "chat de amor" cuentan como contenido para adultos; las de préstamos solo en modo investigación.
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            if (Usage.isResearchMode(prefs) && isLoanApp(pkg)) {
                block("Las apps de préstamos rápidos están bloqueadas.", goHome = true, pkg = pkg)
                return
            }
            if (isDatingApp(pkg)) {
                block("Las apps de citas y \"chat de amor\" están bloqueadas.", goHome = true, pkg = pkg)
                return
            }
        }

        // Del resto de apps (mensajes…) solo usamos el nombre de arriba: nunca su contenido.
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

        // Limpiar mi algoritmo: aprender de los "No me interesa" que toca el usuario.
        if (event.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED && pkg in SOCIAL_APPS) learnFromClick(event)

        // Clic en "Nueva pestaña de incógnito" u opciones parecidas.
        if (event.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED && pkg !in games && !isSettingsLike(pkg)) {
            val clicked = (event.text.joinToString(" ") + " " + (event.contentDescription ?: "")).lowercase()
            if (Commitment.active(prefs) && INCOGNITO_CLICK_PHRASES.any { clicked.contains(it) }) {
                exitIncognito(pkg)
                return
            }
        }

        // Evitar revisar la pantalla demasiadas veces por segundo.
        val now = SystemClock.uptimeMillis()
        val minGap = if (pkg in SOCIAL_APPS) 120 else 350
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && now - lastScan < minGap) return
        lastScan = now

        val root = rootInActiveWindow ?: return
        try {
            when {
                isSettingsLike(pkg) -> if ((prefs.isLocked || protectFilter()) && !updating()) checkSettings(pkg, root)
                pkg in games -> checkGame(root)
                pkg in SOCIAL_APPS -> { checkSocialAds(root); cleanFeed(root) }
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
        var urlNode: AccessibilityNodeInfo? = null
        walk(root, 0) { node ->
            val id = node.viewIdResourceName?.lowercase() ?: ""
            if (watchIncognito && INCOGNITO_IDS.any { id.contains(it) }) incognito = true
            val txt = ((node.text ?: "").toString() + " " + (node.contentDescription ?: "")).lowercase()
            if (watchIncognito && txt.isNotBlank() && INCOGNITO_SCREEN_PHRASES.any { txt.contains(it) }) incognito = true
            if (url == null && URL_BAR_IDS.any { id.endsWith(it) }) {
                url = node.text?.toString()
                @Suppress("DEPRECATION")
                urlNode = AccessibilityNodeInfo.obtain(node)
            }
            !incognito
        }
        if (incognito) {
            exitIncognito(root.packageName?.toString())
            return
        }
        val u = url
        // Página emergente o redirección de anuncios: se cierra esa pestaña y se vuelve a la página anterior.
        if (u != null && prefs.blockAds) {
            val host = u.lowercase().substringAfter("://").substringBefore('/').substringBefore('?').substringBefore(':')
            if (host.contains('.') && Blocklist.isPopup(host)) {
                closePopup()
                return
            }
        }
        if (u != null && u.length > 3 && Blocklist.isBlockedUrl(u, prefs.keywords)) {
            // Pantalla completa solo en modo investigación; si no, la búsqueda simplemente no se muestra
            // y queda Google (con SafeSearch) en la misma pestaña.
            if (Usage.isResearchMode(prefs)) block("Esta página está bloqueada.", goHome = false)
            else replaceTab(root.packageName?.toString(), urlNode, "🔒 Esa búsqueda no está disponible")
            return
        }
        if (u != null && Usage.isResearchMode(prefs)) {
            val lower = u.lowercase()
            val host = lower.substringAfter("://").substringBefore('/').substringBefore('?')
            if ((host.contains('.') && Blocklist.isEntertainment(host)) || Blocklist.ENTERTAINMENT_WORDS.any { lower.contains(it) }) {
                replaceTab(root.packageName?.toString(), urlNode)
            }
        }
    }

    private var lastTabReplace = 0L
    private var lastPopupClose = 0L

    /** Cierra la página emergente: Atrás en una pestaña abierta sola la cierra y vuelve a la que la abrió. */
    private fun closePopup() {
        val now = SystemClock.uptimeMillis()
        if (now - lastPopupClose < 1500) return
        lastPopupClose = now
        performGlobalAction(GLOBAL_ACTION_BACK)
        android.widget.Toast.makeText(this, "🚫 Página emergente cerrada", android.widget.Toast.LENGTH_SHORT).show()
    }

    /**
     * Modo investigación: en vez de cerrar el navegador, la pestaña de entretenimiento
     * se cambia por una página nueva de búsqueda (Google con SafeSearch).
     */
    private fun replaceTab(pkg: String?, urlNode: AccessibilityNodeInfo?,
                           message: String = "📚 Modo investigación: esa página no. Te abrí una pestaña nueva.") {
        val now = SystemClock.uptimeMillis()
        if (now - lastTabReplace < 2500) return
        lastTabReplace = now
        android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_SHORT).show()
        val target = "https://www.google.com/"
        // 1) Escribir la dirección nueva en la barra del mismo navegador (Android 11+).
        if (urlNode != null && Build.VERSION.SDK_INT >= 30) {
            urlNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            handler.postDelayed({
                val ok = try {
                    val field = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
                    if (field != null && field.isEditable) {
                        val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, target) }
                        field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args) &&
                            field.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
                    } else false
                } catch (_: Exception) { false }
                if (!ok) openNewTab(pkg, target)
            }, 350)
            return
        }
        openNewTab(pkg, target)
    }

    private var lastIncognitoExit = 0L

    /** Incógnito: se cierra esa pestaña (Atrás) y queda Google en una pestaña normal, sin sacarte del navegador. */
    private fun exitIncognito(pkg: String?) {
        val now = SystemClock.uptimeMillis()
        if (now - lastIncognitoExit < 2000) return
        lastIncognitoExit = now
        lastAction = now
        performGlobalAction(GLOBAL_ACTION_BACK)
        handler.postDelayed({ openNewTab(pkg, "https://www.google.com/") }, 350)
        android.widget.Toast.makeText(this, "🔒 El modo incógnito está bloqueado", android.widget.Toast.LENGTH_SHORT).show()
    }

    private fun openNewTab(pkg: String?, url: String) {
        val i = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(android.provider.Browser.EXTRA_CREATE_NEW_TAB, true)
            .putExtra(android.provider.Browser.EXTRA_APPLICATION_ID, packageName)
        if (pkg != null) i.setPackage(pkg)
        try { startActivity(i) } catch (_: Exception) {
            try { startActivity(i.setPackage(null)) } catch (_: Exception) { performGlobalAction(GLOBAL_ACTION_BACK) }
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
        // Elegir Vida Saludable como pantalla de inicio es parte de configurarla: nunca se bloquea.
        if (System.currentTimeMillis() < prefs.homeSetupUntil) return
        // Instalar o actualizar nunca se bloquea.
        if (INSTALLER_HINTS.any { pkg.contains(it) } && (updating() || isInstallScreen())) return
        var touchesUs = false
        var dangerous = false
        var vpn = false
        var homeScreen = false
        var removal = false
        walk(root, 0) { node ->
            val txt = ((node.text ?: "").toString() + " " + (node.contentDescription ?: "")).lowercase()
            if (txt.contains("vida saludable")) touchesUs = true
            if (SETTINGS_DANGER_PHRASES.any { txt.contains(it) }) dangerous = true
            if (txt.contains("vpn") || txt.contains("dns privado") || txt.contains("private dns")) vpn = true
            if (HOME_SETUP_PHRASES.any { txt.contains(it) }) homeScreen = true
            if (REMOVAL_PHRASES.any { txt.contains(it) }) removal = true
            true
        }
        // Pantalla "App de inicio" / "Pantalla de inicio predeterminada": permitida si no trae desinstalar ni forzar detención.
        if (homeScreen && !removal && !dangerous && !vpn) return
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
            // Si hoy ya terminaste el modo investigación con tu PIN, no vuelve a empezar solo:
            // solo se cierra la app que ya gastó su tiempo.
            if (prefs.researchEndedDay == Usage.today()) return false
            Usage.startResearchMode(prefs, pkg)
            onResearchStarted()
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
        if (pkg in PHONE_APPS) return false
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

    /** Un anuncio en pantalla: su recuadro y los textos que hay dentro de él. */
    private class AdBox(val rect: android.graphics.Rect, val marker: String) {
        val texts = ArrayList<String>()
    }

    /**
     * YouTube, Facebook, Instagram, TikTok: busca cada anuncio en pantalla ("Patrocinado", "Anuncio"…) y su
     * recuadro. Solo los anuncios que el usuario ya bloqueó (o con texto sexual/préstamos) se tapan, y se tapa
     * exactamente su recuadro (imagen o video), nunca toda la pantalla. Además se toca "No me interesa".
     */
    private fun checkSocialAds(root: AccessibilityNodeInfo) {
        var anyAd = false
        var skip: AccessibilityNodeInfo? = null
        var scrollable: AccessibilityNodeInfo? = null
        val userWords = prefs.keywords
        val boxes = ArrayList<AdBox>()
        val nodeTexts = ArrayList<Pair<android.graphics.Rect, String>>()
        val menus = ArrayList<Pair<android.graphics.Rect, AccessibilityNodeInfo>>()
        val allTexts = ArrayList<String>()
        walk(root, 0) { node ->
            val txt = ((node.text ?: "").toString() + " " + (node.contentDescription ?: "")).lowercase().trim()
            val id = node.viewIdResourceName?.lowercase() ?: ""
            if (txt.isNotEmpty()) {
                val r = android.graphics.Rect(); node.getBoundsInScreen(r)
                if (nodeTexts.size < 300) nodeTexts.add(r to txt)
                if (allTexts.size < 200) allTexts.add(txt)
                if (AD_MARKERS.any { txt == it || txt.startsWith("$it ") || txt.startsWith("$it·") || txt.contains(" · $it") }) {
                    anyAd = true
                    val region = adRegion(node)
                    if (boxes.size < 6 && boxes.none { android.graphics.Rect.intersects(it.rect, region) }) boxes.add(AdBox(region, txt))
                }
                if (skip == null && SKIP_PHRASES.any { txt.startsWith(it) }) {
                    @Suppress("DEPRECATION")
                    skip = AccessibilityNodeInfo.obtain(clickableSelfOrParent(node) ?: node)
                }
                if (menus.size < 30 && MENU_DESC.any { txt.contains(it) }) {
                    @Suppress("DEPRECATION")
                    menus.add(r to AccessibilityNodeInfo.obtain(clickableSelfOrParent(node) ?: node))
                }
            }
            if (id.contains("skip_ad") || id.contains("ad_badge") || id.contains("ad_text")) anyAd = true
            if (scrollable == null && node.isScrollable) {
                @Suppress("DEPRECATION")
                scrollable = AccessibilityNodeInfo.obtain(node)
            }
            true
        }
        // Textos de cada anuncio: solo los que quedan dentro de su recuadro (no los de otras publicaciones).
        for (b in boxes) for ((r, t) in nodeTexts) if (b.rect.contains(r.centerX(), r.centerY()) && b.texts.size < 60) b.texts.add(t)

        val blocked = prefs.blockedAds
        fun isKnown(b: AdBox) = blocked.isNotEmpty() && b.texts.any { t -> blocked.any { x -> t == x || (Blocklist.looksLikeDomain(x) && t.contains(x)) } }
        fun isBad(b: AdBox) = b.texts.any { t -> SUGGESTIVE_AD.containsMatchIn(t) || AGGRESSIVE_AD.containsMatchIn(t) || userWords.any { t.contains(it) } }
        val targets = boxes.filter { isKnown(it) || isBad(it) || prefs.coverAllAds }

        // El botón 🚫 sale en el primer anuncio aún no guardado.
        val unknown = boxes.firstOrNull { !isKnown(it) }
        if (unknown != null) showAdButton(adSignatures(unknown)) else if (boxes.isEmpty()) scheduleAdButtonHide()

        val isYoutube = root.packageName?.toString()?.contains("youtube") == true
        // YouTube: con "Bloquear anuncios" activo, se toca "Saltar" en cualquier anuncio apenas aparece.
        if (anyAd && skip != null && isYoutube && prefs.blockAds && targets.isEmpty()) {
            val now0 = SystemClock.uptimeMillis()
            if (now0 - lastAction > 1200) { lastAction = now0; skip!!.performAction(AccessibilityNodeInfo.ACTION_CLICK) }
            return
        }
        if (targets.isEmpty()) {
            if (adCover != null) scheduleCoverHide()
            return
        }
        // Se tapa cada anuncio en su recuadro exacto (imagen o video y su texto), nunca la pantalla entera.
        val shown = targets.sortedByDescending { it.rect.width().toLong() * it.rect.height() }.take(4)
        showAdCovers(shown.map { it.rect })

        // Anuncio ya bloqueado: decirle a la app "No me interesa" para que no lo vuelva a mostrar.
        shown.firstOrNull { isKnown(it) }?.let { hideAdInApp(it, menus) }
        val now = SystemClock.uptimeMillis()
        if (now - lastAction < 600) return
        lastAction = now
        lastAdHandled = now
        // No se pasa al siguiente video: el anuncio queda tapado (y en silencio). Solo se toca "Saltar" si existe.
        skip?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    // ---------- "No me interesa" en anuncios bloqueados ----------

    private var hideAdStep = 0
    private var hideAdAt = 0L
    private val hiddenAdAt = HashMap<String, Long>()

    /** Toca "Más opciones" del anuncio y luego "No me interesa" / "Ocultar anuncio" / "Dejar de ver este anuncio". */
    private fun hideAdInApp(box: AdBox, menus: List<Pair<android.graphics.Rect, AccessibilityNodeInfo>>) {
        val now = SystemClock.uptimeMillis()
        if (hideAdStep != 0 && now - hideAdAt < 4000) return
        val key = box.texts.take(3).joinToString("|")
        if (now - (hiddenAdAt[key] ?: 0L) < 60_000) return
        val menu = menus.firstOrNull { (r, _) -> box.rect.contains(r.centerX(), r.centerY()) }?.second ?: return
        hiddenAdAt[key] = now
        if (hiddenAdAt.size > 50) hiddenAdAt.clear()
        if (!menu.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return
        hideAdStep = 1; hideAdAt = now
        handler.postDelayed({ clickAdOption() }, 650)
    }

    private fun clickAdOption() {
        val root = rootInActiveWindow ?: run { hideAdStep = 0; return }
        val wanted = if (hideAdStep == 1) AD_HIDE_OPTIONS else AD_HIDE_REASONS
        var option: AccessibilityNodeInfo? = null
        walk(root, 0) { n ->
            val t = ((n.text ?: "").toString() + " " + (n.contentDescription ?: "")).lowercase().trim()
            if (t.isNotEmpty() && t.length < 60 && wanted.any { t.startsWith(it) }) {
                @Suppress("DEPRECATION")
                option = AccessibilityNodeInfo.obtain(clickableSelfOrParent(n) ?: n); false
            } else true
        }
        val o = option
        if (o == null) {
            // El menú abierto no tiene opción para ocultar: se cierra.
            if (hideAdStep == 1) performGlobalAction(GLOBAL_ACTION_BACK)
            hideAdStep = 0; return
        }
        o.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        if (hideAdStep == 1) {
            android.widget.Toast.makeText(this, "🌿 Anuncio bloqueado: le dije a la app \"No me interesa\"", android.widget.Toast.LENGTH_SHORT).show()
            // Algunas apps preguntan el motivo después: se elige "No es relevante".
            hideAdStep = 2; hideAdAt = SystemClock.uptimeMillis()
            handler.postDelayed({ clickAdOption() }, 700)
        } else hideAdStep = 0
    }

    // ---------- Entrenar mi algoritmo (temas que SÍ quiero ver) ----------

    private val lastTrain = HashMap<String, Long>()
    private var trainingTopic: String? = null
    private var trainingUntil = 0L

    /** Al abrir YouTube, Instagram, TikTok o Facebook (máximo cada 3 horas por app) abre la búsqueda de uno de mis temas. */
    private fun maybeTrain(pkg: String) {
        if (!prefs.trainAlgorithm || Usage.isResearchMode(prefs)) return
        val topics = prefs.wantTopics.sorted()
        if (topics.isEmpty()) return
        val now = SystemClock.elapsedRealtime()
        if (now - (lastTrain[pkg] ?: -TRAIN_EVERY) < TRAIN_EVERY) return
        lastTrain[pkg] = now
        val i = prefs.trainIndex
        prefs.trainIndex = i + 1
        val topic = topics[Math.floorMod(i, topics.size)]
        handler.postDelayed({ openTopicSearch(this, pkg, topic); trainingTopic = topic; trainingUntil = SystemClock.uptimeMillis() + 12_000 }, 900)
        handler.postDelayed({ openFirstResult() }, 4_000)
    }

    /** YouTube: en la búsqueda de mi tema, abre el primer video que habla de él (ver es lo que más enseña al algoritmo). */
    private fun openFirstResult() {
        val topic = trainingTopic ?: return
        if (SystemClock.uptimeMillis() > trainingUntil) return
        trainingTopic = null
        val root = rootInActiveWindow ?: return
        if (root.packageName?.toString()?.contains("youtube") != true) return
        val words = topic.split(" ").filter { it.length >= 3 }.ifEmpty { listOf(topic) }
        var target: AccessibilityNodeInfo? = null
        walk(root, 0) { n ->
            val t = ((n.contentDescription ?: "").toString() + " " + (n.text ?: "")).lowercase()
            if (t.length > 15 && words.all { t.contains(it) } && AD_MARKERS.none { t.startsWith(it) } && !n.isEditable) {
                val c = clickableSelfOrParent(n)
                if (c != null) {
                    @Suppress("DEPRECATION")
                    target = AccessibilityNodeInfo.obtain(c); false
                } else true
            } else true
        }
        target?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    // ---------- Limpiar mi algoritmo ----------

    private var pendingMenuAt = 0L
    private var lastClean = 0L
    private val cleanedTexts = HashSet<String>()
    private var userMenuTitle: String? = null
    private var userMenuAt = 0L

    /** Busca publicaciones de temas no deseados y toca "Más opciones" → "No me interesa". */
    private fun cleanFeed(root: AccessibilityNodeInfo) {
        if (!prefs.cleanAlgorithm) return
        val now = SystemClock.uptimeMillis()
        if (now - pendingMenuAt < 2500) { clickNotInterested(root); return }
        val topics = prefs.cleanTopics
        if (topics.isEmpty() || now - lastClean < 4000) return
        var target: AccessibilityNodeInfo? = null
        var title = ""
        walk(root, 0) { node ->
            val t = ((node.text ?: "").toString() + " " + (node.contentDescription ?: "")).lowercase().trim()
            if (t.length >= 8 && t !in cleanedTexts && topics.any { t.contains(it) }) {
                @Suppress("DEPRECATION")
                target = AccessibilityNodeInfo.obtain(node); title = t
                false
            } else true
        }
        val node = target ?: return
        // Subir hasta la publicación y buscar su botón de "Más opciones".
        var item: AccessibilityNodeInfo? = node.parent
        var menu: AccessibilityNodeInfo? = null
        var depth = 0
        while (item != null && depth < 8 && menu == null) {
            walk(item, 0) { n ->
                val d = ((n.contentDescription ?: "").toString() + " " + (n.text ?: "")).lowercase()
                if (MENU_DESC.any { d.contains(it) }) {
                    @Suppress("DEPRECATION")
                    menu = AccessibilityNodeInfo.obtain(clickableSelfOrParent(n) ?: n); false
                } else true
            }
            if (item.isScrollable) break
            item = item.parent
            depth++
        }
        cleanedTexts += title
        lastClean = now
        val m = menu ?: return
        if (m.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            pendingMenuAt = now
            handler.postDelayed({ rootInActiveWindow?.let { clickNotInterested(it) } }, 600)
        }
    }

    private fun clickNotInterested(root: AccessibilityNodeInfo) {
        var option: AccessibilityNodeInfo? = null
        walk(root, 0) { n ->
            val t = ((n.text ?: "").toString() + " " + (n.contentDescription ?: "")).lowercase().trim()
            if (t.isNotEmpty() && NOT_INTERESTED.any { t.startsWith(it) }) {
                @Suppress("DEPRECATION")
                option = AccessibilityNodeInfo.obtain(clickableSelfOrParent(n) ?: n); false
            } else true
        }
        val o = option ?: return
        pendingMenuAt = 0L
        if (o.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            android.widget.Toast.makeText(this, "🧹 Limpiando tu algoritmo: \"No me interesa\"", android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    /** Cuando el usuario toca "Más opciones" y luego "No me interesa", se aprenden palabras de esa publicación. */
    private fun learnFromClick(event: AccessibilityEvent) {
        if (!prefs.cleanAlgorithm) return
        val now = SystemClock.uptimeMillis()
        if (now - pendingMenuAt < 3000) return // fue el guardián, no el usuario
        val clicked = (event.text.joinToString(" ") + " " + (event.contentDescription ?: "")).lowercase().trim()
        if (MENU_DESC.any { clicked.contains(it) }) {
            // Guardar el título más largo cerca del botón tocado.
            var n = event.source
            var best = ""
            var depth = 0
            while (n != null && depth < 6) {
                walk(n, 0) { c ->
                    val t = (c.text ?: c.contentDescription ?: "").toString()
                    if (t.length in 12..200 && t.length > best.length) best = t
                    true
                }
                if (best.isNotEmpty()) break
                n = n.parent
                depth++
            }
            userMenuTitle = best.lowercase().takeIf { it.isNotEmpty() }
            userMenuAt = now
            return
        }
        if (NOT_INTERESTED.any { clicked.startsWith(it) } && now - userMenuAt < 20_000) {
            val title = userMenuTitle ?: return
            val words = Regex("[\\p{L}]{6,}").findAll(title).map { it.value }
                .filter { it !in STOP_WORDS }.distinct().take(3).toList()
            if (words.isNotEmpty()) {
                prefs.cleanTopics = prefs.cleanTopics + words
                android.widget.Toast.makeText(this, "🧹 Aprendí: no te interesa \"${words.joinToString(", ")}\"", android.widget.Toast.LENGTH_SHORT).show()
            }
            userMenuTitle = null
        }
    }

    /** Desliza hacia arriba (siguiente Short / Reel / TikTok). */
    private fun swipeUp(): Boolean {
        val m = resources.displayMetrics
        val path = android.graphics.Path().apply {
            moveTo(m.widthPixels * 0.5f, m.heightPixels * 0.78f)
            lineTo(m.widthPixels * 0.5f, m.heightPixels * 0.22f)
        }
        val g = android.accessibilityservice.GestureDescription.Builder()
            .addStroke(android.accessibilityservice.GestureDescription.StrokeDescription(path, 0, 220))
            .build()
        return try { dispatchGesture(g, null, null) } catch (_: Exception) { false }
    }

    /** Capas que tapan anuncios: una por anuncio en pantalla (puede haber varios en el feed). */
    private val adCovers = ArrayList<android.view.View>()
    private val adCover: android.view.View? get() = adCovers.firstOrNull()
    private var mutedByUs = false
    private val hideCoverTask = Runnable { hideAdCover() }
    private val recheckAdTask = object : Runnable {
        override fun run() {
            if (adCover == null) return
            val r = rootInActiveWindow
            if (r == null || (r.packageName?.toString() ?: "") !in SOCIAL_APPS) { hideAdCover(); return }
            try { checkSocialAds(r) } catch (_: Exception) {}
            handler.postDelayed(this, 250)
        }
    }

    private fun scheduleCoverHide() {
        handler.removeCallbacks(hideCoverTask)
        handler.postDelayed(hideCoverTask, 300)
    }

    /**
     * Zona exacta del anuncio: se sube desde la etiqueta "Patrocinado"/"Anuncio" hasta el elemento de la lista
     * que lo contiene (imagen o video + texto del anunciante + botón), o hasta el reproductor.
     * Como Android da el tamaño visible, un anuncio que va entrando desde abajo se tapa desde su primer borde.
     */
    private fun adRegion(marker: AccessibilityNodeInfo): android.graphics.Rect {
        val screenH = resources.displayMetrics.heightPixels
        val screenW = resources.displayMetrics.widthPixels
        val markerRect = android.graphics.Rect()
        marker.getBoundsInScreen(markerRect)
        var best = android.graphics.Rect(markerRect)
        var cur: AccessibilityNodeInfo? = marker
        var depth = 0
        while (depth < 15) {
            val parent = cur?.parent ?: break
            // El padre es la lista (feed): "cur" es la publicación completa del anuncio.
            if (parent.isScrollable) {
                val r = android.graphics.Rect(); cur!!.getBoundsInScreen(r)
                if (!r.isEmpty) best = r
                break
            }
            val r = android.graphics.Rect(); parent.getBoundsInScreen(r)
            // Sin lista (reproductor o pantalla completa de Shorts/Reels): no pasar de 3/4 de pantalla,
            // salvo que el propio anuncio ocupe toda la pantalla (Shorts, Reels, TikTok).
            if (r.height() > screenH * 0.75) {
                if (best.height() > screenH * 0.6) best = r
                break
            }
            best = r
            cur = parent
            depth++
        }
        // No se encontró el recuadro: se tapa una franja alrededor de la etiqueta (donde va la imagen),
        // nunca toda la pantalla.
        if (best.height() < screenH * 0.08) {
            val top = (markerRect.top - screenH * 0.06).toInt().coerceAtLeast(0)
            best = android.graphics.Rect(0, top, screenW, (top + screenH * 0.42).toInt().coerceAtMost(screenH))
        }
        return best
    }

    private fun coverParams(rect: android.graphics.Rect): android.view.WindowManager.LayoutParams =
        android.view.WindowManager.LayoutParams(
            rect.width(), rect.height(),
            android.view.WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                android.view.WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or android.view.WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            android.graphics.PixelFormat.OPAQUE,
        ).apply {
            gravity = android.view.Gravity.TOP or android.view.Gravity.START
            x = rect.left; y = rect.top
        }

    private fun newCoverView(small: Boolean): android.view.View =
        android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            gravity = android.view.Gravity.CENTER
            setBackgroundColor(android.graphics.Color.parseColor("#1B2E28"))
            addView(android.widget.TextView(context).apply {
                text = "🌿 Anuncio bloqueado"
                textSize = if (small) 13f else 15f
                setTextColor(android.graphics.Color.WHITE)
                gravity = android.view.Gravity.CENTER
            })
            if (!small) addView(android.widget.TextView(context).apply {
                text = BlockedActivity.QUOTES.random()
                textSize = 12f
                setTextColor(android.graphics.Color.parseColor("#B2DFDB"))
                gravity = android.view.Gravity.CENTER
                setPadding(48, 24, 48, 0)
            })
        }

    /** Pone (o mueve) una capa sobre cada anuncio, exactamente en su recuadro. */
    private fun showAdCovers(rects: List<android.graphics.Rect>) {
        handler.removeCallbacks(hideCoverTask)
        val wm = getSystemService(android.view.WindowManager::class.java)
        val minH = resources.displayMetrics.heightPixels * 0.12
        val first = adCovers.isEmpty()
        for ((i, rect) in rects.withIndex()) {
            val existing = adCovers.getOrNull(i)
            if (existing != null) {
                try { wm.updateViewLayout(existing, coverParams(rect)) } catch (_: Exception) {}
            } else {
                val view = newCoverView(rect.height() < minH)
                try { wm.addView(view, coverParams(rect)); adCovers.add(view) } catch (_: Exception) {}
            }
        }
        // Sobran capas (el anuncio ya salió de la pantalla): se quitan.
        while (adCovers.size > rects.size) {
            val v = adCovers.removeAt(adCovers.size - 1)
            try { wm.removeView(v) } catch (_: Exception) {}
        }
        if (!first || adCovers.isEmpty()) return
        // El botón 🚫 queda encima de la capa para poder guardar el anuncio.
        if (adButton != null) { val sigs = adSigs; removeAdButton(); showAdButton(sigs) }
        try {
            val am = getSystemService(android.media.AudioManager::class.java)
            if (!am.isStreamMute(android.media.AudioManager.STREAM_MUSIC)) {
                am.adjustStreamVolume(android.media.AudioManager.STREAM_MUSIC, android.media.AudioManager.ADJUST_MUTE, 0)
                mutedByUs = true
            }
        } catch (_: Exception) {}
        handler.postDelayed(hideCoverTask, 60_000) // seguro: nunca queda pegada
        handler.postDelayed(recheckAdTask, 250)
    }

    private fun hideAdCover() {
        handler.removeCallbacks(hideCoverTask)
        handler.removeCallbacks(recheckAdTask)
        if (adCovers.isEmpty()) return
        val wm = getSystemService(android.view.WindowManager::class.java)
        for (v in adCovers) try { wm.removeView(v) } catch (_: Exception) {}
        adCovers.clear()
        if (mutedByUs) {
            mutedByUs = false
            try {
                getSystemService(android.media.AudioManager::class.java)
                    .adjustStreamVolume(android.media.AudioManager.STREAM_MUSIC, android.media.AudioManager.ADJUST_UNMUTE, 0)
            } catch (_: Exception) {}
        }
    }

    /** Lo que identifica al anuncio: su dominio y el nombre del anunciante (texto junto a "Patrocinado"). */
    private fun adSignatures(box: AdBox): List<String> {
        val texts = box.texts
        val sigs = LinkedHashSet<String>()
        texts.firstNotNullOfOrNull { Blocklist.domainIn(it) }?.let { sigs.add(it) }
        fun useful(t: String) = t.length in 3..60 && !t.first().isDigit() &&
            AD_MARKERS.none { t == it || t.startsWith(it) } && SKIP_PHRASES.none { t.contains(it) } &&
            MENU_DESC.none { t.contains(it) } && !t.contains("bloquear este anuncio")
        val markerAt = texts.indexOf(box.marker)
        if (markerAt >= 0) {
            val near = listOfNotNull(texts.getOrNull(markerAt - 1), texts.getOrNull(markerAt + 1), texts.getOrNull(markerAt - 2))
            near.firstOrNull { useful(it) }?.let { sigs.add(it) }
            // "Anunciante · Patrocinado": el nombre va pegado a la etiqueta.
            val m = box.marker.split("·").map { it.trim() }.firstOrNull { useful(it) }
            if (m != null) sigs.add(m)
        }
        if (sigs.isEmpty()) texts.firstOrNull { useful(it) }?.let { sigs.add(it) }
        return sigs.take(3)
    }

    private var adButton: android.view.View? = null
    private var adSigs: List<String> = emptyList()
    private val hideAdButtonTask = Runnable { removeAdButton() }

    private fun scheduleAdButtonHide() {
        if (adButton == null) return
        handler.removeCallbacks(hideAdButtonTask)
        handler.postDelayed(hideAdButtonTask, 4000)
    }

    private fun showAdButton(sigs: List<String>) {
        if (sigs.isEmpty()) return
        adSigs = sigs
        handler.removeCallbacks(hideAdButtonTask)
        handler.postDelayed(hideAdButtonTask, 15_000)
        if (adButton != null) return
        val d = resources.displayMetrics.density
        val btn = android.widget.TextView(this).apply {
            text = "🚫"
            contentDescription = "Bloquear este anuncio"
            textSize = 22f
            gravity = android.view.Gravity.CENTER
            width = (48 * d).toInt(); height = (48 * d).toInt()
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(android.graphics.Color.parseColor("#E6C62828"))
            }
            setOnClickListener {
                val list = adSigs
                prefs.blockedAds = prefs.blockedAds + list
                removeAdButton()
                if (list.any { Blocklist.looksLikeDomain(it) }) FilterVpnService.reset(this@GuardAccessibilityService)
                android.widget.Toast.makeText(this@GuardAccessibilityService, "🌿 Anuncio bloqueado: no volverá a aparecer", android.widget.Toast.LENGTH_SHORT).show()
                lastAction = 0L
                rootInActiveWindow?.let { checkSocialAds(it) }
            }
        }
        val lp = android.view.WindowManager.LayoutParams(
            android.view.WindowManager.LayoutParams.WRAP_CONTENT, android.view.WindowManager.LayoutParams.WRAP_CONTENT,
            android.view.WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or android.view.WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            android.graphics.PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = android.view.Gravity.TOP or android.view.Gravity.END
            x = (12 * d).toInt(); y = (90 * d).toInt()
        }
        try {
            getSystemService(android.view.WindowManager::class.java).addView(btn, lp)
            adButton = btn
        } catch (_: Exception) {}
    }

    private fun removeAdButton() {
        handler.removeCallbacks(hideAdButtonTask)
        val v = adButton ?: return
        adButton = null
        try { getSystemService(android.view.WindowManager::class.java).removeView(v) } catch (_: Exception) {}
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

    private var keyboardCache: Set<String>? = null

    private fun isKeyboard(pkg: String): Boolean {
        val p = pkg.lowercase()
        if (KEYBOARD_HINTS.any { p.contains(it) }) return true
        val list = keyboardCache ?: try {
            getSystemService(android.view.inputmethod.InputMethodManager::class.java)
                .inputMethodList.map { it.packageName }.toSet()
        } catch (_: Exception) { emptySet() }.also { keyboardCache = it }
        return pkg in list
    }

    /** Durante una actualización iniciada desde la app, se permite el instalador. */
    private fun updating() = System.currentTimeMillis() < prefs.allowInstallerUntil

    /** Pantalla de instalar o actualizar una app (no de desinstalar). */
    private fun isInstallScreen(): Boolean {
        val root = rootInActiveWindow ?: return false
        var install = false
        var uninstall = false
        walk(root, 0) { node ->
            val t = ((node.text ?: "").toString() + " " + (node.contentDescription ?: "")).lowercase()
            // Desinstalar, detener, desactivar, borrar datos o tocar accesibilidad/VPN: sigue protegido.
            if (REMOVAL_PHRASES.any { t.contains(it) } || SETTINGS_DANGER_PHRASES.any { t.contains(it) } ||
                t.contains("accesibilidad") || t.contains("accessibility") || t.contains("vpn")) uninstall = true
            else if (INSTALL_PHRASES.any { t.contains(it) }) install = true
            !uninstall
        }
        val ok = install && !uninstall
        // Mientras dura la instalación (verificar, instalar, abrir), el instalador sigue libre.
        if (ok) prefs.allowInstallerUntil = System.currentTimeMillis() + 5 * 60 * 1000L
        return ok
    }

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

    /** Al terminar el modo investigación con el PIN: quitar todo lo que quedó de él. */
    fun onResearchEnded() {
        allowedCache.clear()
        lastTimeCheck.clear()
        hideOverlay(goHome = false)
        refreshScope()
        syncOwner(force = true)
    }

    /** Al empezar el modo investigación: aplicar ya, cerrar apps de entretenimiento y renovar la VPN. */
    fun onResearchStarted() {
        allowedCache.clear()
        refreshScope()
        syncOwner(force = true)
        FilterVpnService.reset(this)
        Thread {
            try {
                val am = getSystemService(android.app.ActivityManager::class.java)
                for (p in SOCIAL_APPS + games + setOf("com.whatsapp", "com.whatsapp.w4b")) am.killBackgroundProcesses(p)
            } catch (_: Exception) {}
        }.start()
    }

    // ---------- Capa gris encima de la app bloqueada ----------

    private var overlay: android.view.View? = null
    private var overlayPkg: String? = null

    /** Tapa la app bloqueada con una capa gris que no deja tocar nada (no necesita permisos extra). */
    private fun showOverlay(reason: String, pkg: String?) {
        val wm = getSystemService(android.view.WindowManager::class.java)
        overlayPkg = pkg
        if (overlay != null) return
        handler.postDelayed({ hideOverlay(goHome = false) }, 45_000) // seguro: nunca queda pegada
        val lp = android.view.WindowManager.LayoutParams(
            android.view.WindowManager.LayoutParams.MATCH_PARENT, android.view.WindowManager.LayoutParams.MATCH_PARENT,
            android.view.WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            android.view.WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or android.view.WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            android.graphics.PixelFormat.OPAQUE,
        )
        val onBrowser: (() -> Unit)? = if (Usage.isResearchMode(prefs)) ({
            hideOverlay(goHome = false)
            try {
                startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://www.google.com/"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) { performGlobalAction(GLOBAL_ACTION_HOME) }
        }) else null
        // Bloqueado 3 segundos con la frase; después salen "Volver al inicio" y "Abrir el navegador".
        val view = BlockedView.create(this, reason, pkg?.let { Scope.label(this, it) }, onBrowser) { hideOverlay(goHome = true) }
        try {
            wm.addView(view, lp)
            overlay = view
        } catch (_: Exception) {
            showBlocked(reason, pkg)
        }
    }

    private fun hideOverlay(goHome: Boolean) {
        val v = overlay ?: return
        overlay = null
        overlayPkg = null
        try { getSystemService(android.view.WindowManager::class.java).removeView(v) } catch (_: Exception) {}
        if (goHome) performGlobalAction(GLOBAL_ACTION_HOME)
    }

    private fun block(reason: String, goHome: Boolean, pkg: String? = null) {
        val now = SystemClock.uptimeMillis()
        if (goHome) {
            // Apps bloqueadas: capa gris al instante (no se puede tocar nada), al inicio y se cierra la app.
            showOverlay(reason, pkg)
            performGlobalAction(GLOBAL_ACTION_HOME)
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
        const val TRAIN_EVERY = 3 * 60 * 60 * 1000L

        /** Abre la búsqueda de un tema dentro de la red social. */
        fun openTopicSearch(context: Context, pkg: String, topic: String) {
            val q = android.net.Uri.encode(topic)
            val tag = topic.replace(Regex("[^\\p{L}\\p{N}]"), "")
            val intents = when {
                pkg.contains("youtube") -> listOf(
                    Intent(Intent.ACTION_SEARCH).setPackage(pkg).putExtra("query", topic),
                    Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://www.youtube.com/results?search_query=$q")).setPackage(pkg),
                )
                pkg.contains("instagram") -> listOf(
                    Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://www.instagram.com/explore/tags/$tag/")).setPackage(pkg),
                )
                pkg.contains("facebook") -> listOf(
                    Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://www.facebook.com/search/top/?q=$q")).setPackage(pkg),
                )
                pkg in FEED_SWIPE_APPS || pkg.contains("musically") -> listOf(
                    Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://www.tiktok.com/search?q=$q")).setPackage(pkg),
                    Intent(Intent.ACTION_VIEW, android.net.Uri.parse("snssdk1233://search?keyword=$q")).setPackage(pkg),
                )
                pkg.contains("pinterest") -> listOf(
                    Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://www.pinterest.com/search/pins/?q=$q")).setPackage(pkg),
                )
                pkg.contains("twitter") -> listOf(
                    Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://twitter.com/search?q=$q")).setPackage(pkg),
                )
                else -> emptyList()
            }
            for (i in intents) {
                try { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return } catch (_: Exception) {}
            }
        }

        val MENU_DESC = listOf("más opciones", "mas opciones", "more options", "menú de acciones", "menu de acciones",
            "action menu", "opciones de la publicación", "más acciones", "more actions")
        /** Opciones del menú de un anuncio para no volver a verlo. */
        val AD_HIDE_OPTIONS = listOf("no me interesa", "not interested", "dejar de ver este anuncio", "detener anuncio",
            "stop seeing this ad", "ocultar anuncio", "hide ad", "bloquear anuncio", "block ad", "no ver este anuncio",
            "ocultar este anuncio", "no relevante", "no es relevante")
        /** Motivo que algunas apps piden después de ocultar el anuncio. */
        val AD_HIDE_REASONS = listOf("no es relevante", "no relevante", "irrelevante", "irrelevant", "not relevant",
            "repetitivo", "repetitive", "lo veo demasiado", "seen it too many times", "no me interesa", "not interested")
        val NOT_INTERESTED = listOf("no me interesa", "not interested", "no recomendar el canal", "don't recommend channel",
            "ocultar publicación", "ocultar publicacion", "hide post", "mostrar menos", "show less", "no me gusta este video")
        val STOP_WORDS = setOf("cuando", "porque", "siempre", "nuestro", "nuestra", "puedes", "videos", "ustedes", "también",
            "tambien", "mientras", "después", "despues", "contra", "aunque", "minutos", "segundos", "visualizaciones",
            "suscriptores", "publicación", "historia", "facebook", "instagram", "youtube", "tiktok")

        val KEYBOARD_HINTS = listOf("keyboard", "inputmethod", "baidu.input", "swiftkey", "gboard", "securekb", ".ime")

        val INSTALL_PHRASES = listOf("instalar", "actualizar", "install", "update", "instalando", "installing",
            "verificando", "verifying", "app instalada", "app installed")
        val INSTALLER_HINTS = listOf("packageinstaller", "installer", "appdetail", "securitypermission", "safecenter")

        /** Apps de videos en vertical: se pasa al siguiente deslizando hacia arriba. */
        val FEED_SWIPE_APPS = setOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill", "com.ss.android.ugc.aweme")

        /** Apps de citas y préstamos: siempre bloqueadas. */
        fun alwaysBlocked(pkg: String): Boolean {
            val p = pkg.lowercase()
            return pkg in DATING_APPS || pkg in PRIVATE_ONLY_APPS || DATING_HINTS.any { p.contains(it) }
        }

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

        val PHONE_APPS = setOf(
            "com.android.phone", "com.android.server.telecom", "com.android.incallui", "com.google.android.dialer",
            "com.android.dialer", "com.oplus.dialer", "com.coloros.dialer", "com.oplus.incallui",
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

        // Pantallas para elegir la app de inicio (Android y ColorOS).
        val HOME_SETUP_PHRASES = listOf(
            "app de inicio", "aplicación de inicio", "aplicacion de inicio", "pantalla de inicio predeterminada",
            "inicio predeterminad", "iniciador predeterminado", "launcher predeterminado", "home app", "default home",
            "default launcher", "inicio vida saludable",
        )
        val REMOVAL_PHRASES = listOf(
            "desinstalar", "uninstall", "forzar", "force stop", "detener", "borrar datos", "clear data",
            "borrar almacenamiento", "clear storage", "desactivar", "disable",
        )

        // Ajustes que sirven para apagar la protección.
        val SETTINGS_DANGER_PHRASES = listOf(
            "dns privado", "private dns", "administrador del dispositivo", "device admin",
            "apps de administración", "device admin apps",
        )
    }
}
