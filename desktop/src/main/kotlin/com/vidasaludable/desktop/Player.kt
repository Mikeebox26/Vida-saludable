package com.vidasaludable.desktop

import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinDef
import com.sun.jna.platform.win32.WinUser
import com.sun.net.httpserver.HttpServer
import java.awt.Component
import java.awt.GraphicsEnvironment
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URLDecoder
import javax.swing.SwingUtilities

/**
 * Reproductor propio de Crece TV. YouTube da "error 153" cuando el video se abre suelto, sin una página que lo
 * contenga. Por eso la app sirve su propia página en 127.0.0.1 (solo este computador la ve) con el video
 * incrustado, sin los controles ni las sugerencias de YouTube: solo botones con íconos que aparecen al mover el ratón.
 *
 * La página se muestra en una ventana de Edge en modo app que se mete DENTRO de la ventana de Crece TV y la
 * llena. Con el botón de ventana emergente sale como mini reproductor sin barra de título, siempre encima de
 * todo (como el de YouTube), con solo: volver a la app, anterior, pausa/reproducir y siguiente.
 * Los subtítulos no van dentro del video: se ven debajo del reproductor (ver SubtitleBar).
 */
object Player {

    @Volatile private var port = 0
    @Volatile private var current: YouTube.Video? = null
    @Volatile private var list: List<YouTube.Video> = emptyList()
    @Volatile private var seq = 0
    @Volatile var floating = false
        private set
    /** El video ocupa toda la ventana de Crece TV (si no, se ve en el panel de la derecha, junto a la lista). */
    @Volatile var expanded = false
        private set

    /** La ventana de Crece TV la pone: dónde va el video dentro de la app. */
    @Volatile var stage: Component? = null
    /** Avisa a la ventana de Crece TV que cambió el modo (dentro / flotante / cerrado). */
    @Volatile var onChange: (() -> Unit)? = null

    @Volatile private var hwnd: WinDef.HWND? = null

    // Subtítulos: el texto se baja en la app y se muestra según el segundo que avisa la página.
    @Volatile private var cues: List<Captions.Cue>? = null
    @Volatile private var cuesFor = ""
    /** true si no se pudieron bajar los subtítulos: entonces se muestran dentro del video (respaldo). */
    @Volatile private var subsInVideo = false
    @Volatile private var timeMs = 0L
    @Volatile private var timeAt = 0L
    @Volatile private var paused = true

    val playing get() = current != null
    val title get() = current?.title.orEmpty()

    /** El texto del subtítulo que toca ahora (vacío si no hay). */
    fun subtitleNow(): String = subtitleWord().first

    /** El texto que toca ahora y cuál de sus palabras se está diciendo (para pintarla de color). */
    fun subtitleWord(): Pair<String, Int> {
        val c = cues ?: return "" to -1
        if (Config.subtitles.isBlank() || current == null) return "" to -1
        val ms = timeMs + if (paused) 0 else (System.currentTimeMillis() - timeAt).coerceAtMost(1500)
        val cue = Captions.cueAt(c, ms) ?: return "" to -1
        return cue.words.joinToString(" ") to cue.wordAt(ms)
    }

    @Synchronized private fun start(): Int {
        if (port != 0) return port
        val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        server.createContext("/") { ex ->
            val q = (ex.requestURI.rawQuery ?: "").split('&').mapNotNull {
                val i = it.indexOf('='); if (i < 0) null else it.substring(0, i) to URLDecoder.decode(it.substring(i + 1), "UTF-8")
            }.toMap()
            var type = "text/html; charset=utf-8"
            val body = when (ex.requestURI.path) {
                "/ver" -> page()
                "/estado" -> {
                    type = "application/json; charset=utf-8"
                    val v = current
                    val i = list.indexOfFirst { it.id == v?.id }
                    Json.write(mapOf("seq" to seq, "id" to v?.id.orEmpty(), "title" to v?.title.orEmpty(), "flotante" to floating, "grande" to expanded,
                        "subs" to Config.subtitles, "subsInVideo" to subsInVideo, "prev" to (i > 0), "next" to (i >= 0 && i < list.size - 1)))
                }
                "/t" -> {
                    q["t"]?.toDoubleOrNull()?.let { timeMs = (it * 1000).toLong(); timeAt = System.currentTimeMillis() }
                    paused = q["p"] == "1"
                    frameSize(q["cap"]?.toDoubleOrNull(), q["side"]?.toDoubleOrNull())
                    if (q["fin"] == "1") SwingUtilities.invokeLater { step(1) }
                    "ok"
                }
                "/subs" -> {
                    q["l"]?.takeIf { it in listOf("", "es", "en") }?.let { Config.subtitles = it; loadCaptions(); seq++ }
                    "ok"
                }
                "/flotante" -> { SwingUtilities.invokeLater { setFloating(!floating) }; "ok" }
                "/grande" -> { SwingUtilities.invokeLater { expanded = !expanded; seq++; onChange?.invoke() }; "ok" }
                "/volver" -> { SwingUtilities.invokeLater { if (floating) backToApp() else back() }; "ok" }
                "/siguiente" -> { SwingUtilities.invokeLater { step(1) }; "ok" }
                "/anterior" -> { SwingUtilities.invokeLater { step(-1) }; "ok" }
                "/mover" -> { move(q); "ok" }
                else -> "<h1>Crece TV</h1>"
            }
            val bytes = body.toByteArray(Charsets.UTF_8)
            ex.responseHeaders.add("Content-Type", type)
            ex.responseHeaders.add("Referrer-Policy", "strict-origin-when-cross-origin")
            ex.responseHeaders.add("Cache-Control", "no-store")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        server.executor = java.util.concurrent.Executors.newFixedThreadPool(3) { Thread(it).apply { isDaemon = true } }
        server.start()
        port = server.address.port
        return port
    }

    // ---------- Reproducir ----------

    private fun edge(): String? = listOfNotNull(System.getenv("ProgramFiles(x86)"), System.getenv("ProgramFiles"))
        .map { File(it, "Microsoft\\Edge\\Application\\msedge.exe") }.firstOrNull { it.exists() }?.absolutePath

    /** Pone el video ([playlist] = la lista de donde salió, para anterior/siguiente). Reusa la ventana si ya existe. */
    fun play(v: YouTube.Video, playlist: List<YouTube.Video> = listOf(v)) {
        val url = "http://127.0.0.1:${start()}/ver"
        current = v; seq++
        if (playlist.any { it.id == v.id }) list = playlist
        timeMs = 0; timeAt = System.currentTimeMillis(); paused = false
        loadCaptions()
        onChange?.invoke()
        SubtitleBar.update()
        val h = hwnd
        if (h != null && Win.isWindows && User32.INSTANCE.IsWindow(h)) { place(); return }
        val edge = edge()
        if (!Win.isWindows || edge == null) { Win.openUrl(url); return }
        val profile = File(System.getenv("LOCALAPPDATA") ?: Config.dir.absolutePath, "VidaSaludable\\reproductor").absolutePath
        // Se abre fuera de la pantalla y enseguida se mete dentro de Crece TV.
        val cmd = File(Config.dir, "ver-video.cmd")
        cmd.writeText("@start \"\" \"$edge\" --app=$url --user-data-dir=\"$profile\" --no-first-run --autoplay-policy=no-user-gesture-required --disable-background-media-suspend --disable-renderer-backgrounding --disable-backgrounding-occluded-windows --window-position=-3000,-3000 --window-size=960,580\r\n")
        Win.run("runas", "/trustlevel:0x20000", "cmd /c ${cmd.absolutePath}", timeoutSec = 15)
        Thread({ adopt() }, "reproductor").apply { isDaemon = true; start() }
    }

    /** Anterior (-1) o siguiente (+1) de la lista. */
    private fun step(d: Int) {
        val i = list.indexOfFirst { it.id == current?.id }
        val v = list.getOrNull(i + d) ?: return
        play(v, list)
    }

    /** Baja los subtítulos del video actual en el idioma elegido (en otro hilo). */
    private fun loadCaptions() {
        val v = current ?: return
        val lang = Config.subtitles
        val key = "${v.id}|$lang"
        if (key == cuesFor) return
        cuesFor = key; cues = null; subsInVideo = false
        if (lang.isBlank()) return
        Thread({
            val c = Captions.load(v.id, lang)
            if (cuesFor != key) return@Thread
            cues = c
            // Los subtítulos de YouTube nunca se ven dentro del video: solo los propios, debajo.
        }, "subtitulos").apply { isDaemon = true; start() }
    }

    /** "Volver" dentro de la app: de pantalla completa al panel; desde el panel se cierra el video (la ventana queda lista). */
    fun back() {
        if (expanded) { expanded = false; seq++; onChange?.invoke(); return }
        current = null; seq++
        cues = null; cuesFor = ""
        place()
        onChange?.invoke()
        SubtitleBar.update()
    }

    /** Desde la ventana emergente: el video vuelve a la ventana de Crece TV. */
    private fun backToApp() {
        expanded = false
        CreceWindow.open()
        SwingUtilities.invokeLater { setFloating(false) }
    }

    /** Cierra el reproductor. */
    fun close() {
        current = null; seq++
        cues = null; cuesFor = ""
        hwnd?.let { if (Win.isWindows) User32.INSTANCE.PostMessage(it, WinUser.WM_CLOSE, null, null) }
        hwnd = null; floating = false
        keepOnTop?.stop()
        place()
        onChange?.invoke()
        SubtitleBar.update()
    }

    /** Busca la ventana nueva del reproductor (su título empieza con "Crece TV") y la mete en la app. */
    private fun adopt() {
        val u = User32.INSTANCE
        repeat(60) {
            Thread.sleep(250)
            var found: WinDef.HWND? = null
            u.EnumWindows({ h, _ ->
                val buf = CharArray(256)
                u.GetWindowText(h, buf, buf.size)
                val t = Native.toString(buf)
                if (t.startsWith("Crece TV") && u.IsWindowVisible(h)) {
                    val cls = CharArray(64); u.GetClassName(h, cls, cls.size)
                    if (Native.toString(cls).startsWith("Chrome_WidgetWin")) { found = h; return@EnumWindows false }
                }
                true
            }, null)
            if (found != null) {
                hwnd = found
                SwingUtilities.invokeLater { setFloating(floating, force = true) }
                return
            }
        }
        Log.w("reproductor: no apareció la ventana")
    }

    private const val WS_CHILD = 0x40000000
    private const val WS_POPUP = 0x80000000.toInt()
    private const val WS_OVERLAPPEDWINDOW = 0x00CF0000
    private const val WS_VISIBLE = 0x10000000
    private val TOPMOST = WinDef.HWND(Pointer.createConstant(-1))

    /*
     * Edge dibuja su propia barra de título ("Crece TV" con minimizar, maximizar y cerrar) aunque se le quiten los
     * estilos de Windows. Por eso la ventana de Edge se mete dentro de un "marco" propio (un Canvas con ventana
     * nativa) y se corre hacia arriba justo lo que mide esa barra: el marco la recorta y solo se ve el video.
     * La página avisa cuánto mide la barra (outerHeight − innerHeight).
     */
    @Volatile private var capDip = 33.0
    @Volatile private var sideDip = 0.0

    /** Marco dentro de Crece TV (el panel del video). */
    val embedHost: java.awt.Canvas = java.awt.Canvas().apply { background = java.awt.Color.BLACK }
    /** Marco del mini reproductor: una ventana sin bordes, siempre encima. */
    private val floatHost = java.awt.Canvas().apply { background = java.awt.Color.BLACK }
    private var floatWin: javax.swing.JWindow? = null
    private var keepOnTop: javax.swing.Timer? = null

    init {
        val refit = object : java.awt.event.ComponentAdapter() {
            override fun componentResized(e: java.awt.event.ComponentEvent) = fit()
            override fun componentShown(e: java.awt.event.ComponentEvent) = fit()
        }
        embedHost.addComponentListener(refit)
        floatHost.addComponentListener(refit)
    }

    private fun scale() = GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice.defaultConfiguration.defaultTransform.scaleX

    private fun floatWindow(): javax.swing.JWindow = floatWin ?: javax.swing.JWindow().also { w ->
        w.isAlwaysOnTop = true
        w.type = java.awt.Window.Type.UTILITY
        w.background = java.awt.Color.BLACK
        w.contentPane.layout = java.awt.BorderLayout()
        w.contentPane.add(floatHost, java.awt.BorderLayout.CENTER)
        val r = GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
        // Por defecto: pequeña, en la esquina de abajo a la derecha, justo encima de la barra de tareas (como pidió Mateo).
        val ww = 340; val hh = ww * 9 / 16
        w.setBounds(r.x + r.width - ww - 12, r.y + r.height - hh - 8, ww, hh)
        floatWin = w
    }

    /** Muestra el marco que toca (o ninguno) y mete ahí la ventana de Edge. */
    private fun syncHosts() {
        val on = current != null
        embedHost.isVisible = on && !floating
        if (floating && on) {
            val w = floatWindow()
            if (!w.isVisible) w.isVisible = true
            w.isAlwaysOnTop = true
        } else floatWin?.isVisible = false
        SwingUtilities.invokeLater { attach() }
    }

    /** Mete la ventana de Edge en el marco actual (como ventana hija, sin estilos de ventana propia). */
    private fun attach() {
        if (!Win.isWindows) return
        val h = hwnd ?: return
        val u = User32.INSTANCE
        if (!u.IsWindow(h)) { hwnd = null; return }
        val host = if (floating) floatHost else embedHost
        if (!host.isDisplayable || !host.isShowing) return
        val ph = WinDef.HWND(Native.getComponentPointer(host) ?: return)
        val style = u.GetWindowLong(h, WinUser.GWL_STYLE)
        val want = (style and WS_OVERLAPPEDWINDOW.inv() and WS_POPUP.inv()) or WS_CHILD or WS_VISIBLE
        if (style != want) u.SetWindowLong(h, WinUser.GWL_STYLE, want)
        if (u.GetParent(h) != ph) u.SetParent(h, ph)
        fit()
    }

    /** Ajusta Edge al marco, corrida hacia arriba para que la barra de título quede fuera (recortada). */
    private fun fit() {
        if (!Win.isWindows) return
        val h = hwnd ?: return
        val host = if (floating) floatHost else embedHost
        if (!host.isShowing) return
        val sc = scale()
        val top = (capDip * sc).toInt(); val side = (sideDip * sc).toInt()
        User32.INSTANCE.SetWindowPos(h, null, -side, -top, (host.width * sc).toInt() + 2 * side, (host.height * sc).toInt() + top + side,
            0x0004 /* NOZORDER */ or 0x0040 /* SHOWWINDOW */ or 0x0020 /* FRAMECHANGED */)
    }

    /** La página dice cuánto mide la barra de Edge (en puntos); si cambió, se vuelve a ajustar. */
    private fun frameSize(top: Double?, side: Double?) {
        if (top == null || side == null || top < 0 || top > 120 || side < 0 || side > 20) return
        if (Math.abs(top - capDip) < 0.5 && Math.abs(side - sideDip) < 0.5) return
        capDip = top; sideDip = side
        SwingUtilities.invokeLater { fit() }
    }

    /** Dentro de la app (false) o mini reproductor encima de todo, sin barra de título (true). */
    fun setFloating(on: Boolean, force: Boolean = false) {
        if (!Win.isWindows) return
        val h = hwnd ?: return
        if (!User32.INSTANCE.IsWindow(h)) { hwnd = null; current = null; floating = false; onChange?.invoke(); syncHosts(); SubtitleBar.update(); return }
        if (on == floating && !force) return
        if (!on && !embedHost.isDisplayable) { floating = true; syncHosts(); return }
        floating = on
        seq++
        syncHosts()
        keepOnTop?.stop()
        if (on) {
            // Siempre encima: se vuelve a poner arriba por si otro programa se puso encima.
            keepOnTop = javax.swing.Timer(1500) {
                val w = floatWin
                if (!floating || w == null || !w.isVisible) { (it.source as javax.swing.Timer).stop(); return@Timer }
                w.isAlwaysOnTop = true
                Native.getComponentPointer(w)?.let { p ->
                    User32.INSTANCE.SetWindowPos(WinDef.HWND(p), TOPMOST, 0, 0, 0, 0, 0x0001 /* NOSIZE */ or 0x0002 /* NOMOVE */ or 0x0010 /* NOACTIVATE */)
                }
                SubtitleBar.update()
            }.apply { start() }
        }
        onChange?.invoke()
        SubtitleBar.update()
    }

    // Arrastrar el mini reproductor: la página manda cuánto se movió el ratón desde que se apretó (en píxeles reales).
    @Volatile private var dragFrom: java.awt.Rectangle? = null

    private fun move(q: Map<String, String>) = SwingUtilities.invokeLater {
        val w = floatWin
        if (!floating || w == null) return@invokeLater
        if (q["s"] == "1") { dragFrom = w.bounds; return@invokeLater }
        val r = dragFrom ?: return@invokeLater
        val sc = scale()
        val dx = ((q["dx"]?.toDoubleOrNull() ?: 0.0) / sc).toInt()
        val dy = ((q["dy"]?.toDoubleOrNull() ?: 0.0) / sc).toInt()
        if (q["tam"] == "1") {
            // Agrandar con la esquina, siempre en 16:9.
            val ww = (r.width + dx).coerceIn(320, 1600)
            w.setSize(ww, ww * 9 / 16)
        } else w.setLocation(r.x + dx, r.y + dy)
        SubtitleBar.update()
    }

    /** Lo llama Crece TV cuando cambia de tamaño o de modo. */
    fun place() = SwingUtilities.invokeLater { syncHosts() }

    /** Dónde está el mini reproductor en la pantalla, o null si no está flotando. */
    fun floatingBounds(): java.awt.Rectangle? = floatWin?.takeIf { floating && it.isVisible }?.bounds

    // ---------- Página ----------

    private fun page(): String = """<!doctype html>
<html lang="es"><head><meta charset="utf-8"><meta name="referrer" content="strict-origin-when-cross-origin">
<title>Crece TV</title>
<style>
  html,body{margin:0;height:100%;background:#000;color:#fff;font-family:"Segoe UI",sans-serif;overflow:hidden;user-select:none}
  #wrap{position:absolute;inset:0}
  #wrap iframe,#p{width:100%;height:100%;border:0;display:block}
  /* Capa encima del video: recibe los clics (YouTube no muestra sus menús ni sugerencias). */
  #cover{position:absolute;inset:0;cursor:default}
  #paused{position:absolute;inset:0;background:rgba(0,0,0,.82);display:none;align-items:center;justify-content:flex-end;flex-direction:column;padding-bottom:40px;box-sizing:border-box}
  /* Sin reproducir: no se ve nada de YouTube (ni su botón ni su título), solo nuestros botones. */
  body.stopped #wrap{opacity:0}
  body.stopped #ui{opacity:1}
  body.stopped #ui .b{pointer-events:auto}
  #paused .t{max-width:80%;text-align:center;font-size:15px;opacity:.85}
  #ui{position:absolute;inset:0;opacity:0;transition:opacity .25s;pointer-events:none}
  #ui.on{opacity:1}
  #ui.on .b{pointer-events:auto}
  .shade{position:absolute;left:0;right:0;height:90px;pointer-events:none}
  .top{top:0;background:linear-gradient(rgba(0,0,0,.65),transparent)}
  .bottom{bottom:0;background:linear-gradient(transparent,rgba(0,0,0,.7))}
  .b{position:absolute;width:44px;height:44px;border-radius:50%;border:0;background:rgba(20,20,20,.55);display:flex;align-items:center;justify-content:center;cursor:pointer;padding:0}
  .b:hover{background:rgba(255,255,255,.22)}
  .b svg{width:24px;height:24px;fill:#fff}
  .b.big{width:68px;height:68px}
  .b.big svg{width:38px;height:38px}
  .b.off{opacity:.3;pointer-events:none!important}
  #back{top:12px;left:12px} #pop{top:12px;right:12px} #full{top:12px;right:64px} #cc{top:12px;right:116px}
  #mid{position:absolute;left:50%;top:50%;transform:translate(-50%,-50%);display:flex;gap:28px;align-items:center}
  #mid .b{position:static}
  #bar{position:absolute;left:16px;right:16px;bottom:14px;height:5px;background:rgba(255,255,255,.3);border-radius:3px;cursor:pointer}
  #fill{height:100%;width:0;background:#5fd39a;border-radius:3px}
  #grip{position:absolute;right:0;bottom:0;width:22px;height:22px;cursor:nwse-resize;display:none}
  #grip svg{width:22px;height:22px;fill:rgba(255,255,255,.7)}
  #cclabel{position:absolute;top:58px;right:52px;font-size:12px;background:rgba(0,0,0,.6);padding:3px 8px;border-radius:6px;display:none}
  body.mini #cc,body.mini #pop,body.mini #bar,body.mini #full{display:none}
  body.mini #grip{display:block}
  body.mini .b{width:38px;height:38px} body.mini .b svg{width:21px;height:21px}
  body.mini .b.big{width:54px;height:54px} body.mini .b.big svg{width:30px;height:30px}
  body.mini #mid{gap:18px}
</style></head>
<body class="stopped">
<div id="wrap"><div id="p"></div></div>
<div id="cover"></div>
<div id="paused"><div class="t" id="pt"></div></div>
<div id="ui">
  <div class="shade top"></div><div class="shade bottom"></div>
  <button class="b" id="back" title="Volver"><svg viewBox="0 0 24 24"><path d="M20 11H7.8l5.6-5.6L12 4l-8 8 8 8 1.4-1.4L7.8 13H20z"/></svg></button>
  <button class="b" id="cc" title="Subtítulos"><svg viewBox="0 0 24 24"><path d="M19 4H5a2 2 0 0 0-2 2v12a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2V6a2 2 0 0 0-2-2zm-8 7H9.5v-.5h-2v3h2V13H11v1a1 1 0 0 1-1 1H7a1 1 0 0 1-1-1v-4a1 1 0 0 1 1-1h3a1 1 0 0 1 1 1zm7 0h-1.5v-.5h-2v3h2V13H18v1a1 1 0 0 1-1 1h-3a1 1 0 0 1-1-1v-4a1 1 0 0 1 1-1h3a1 1 0 0 1 1 1z"/></svg></button>
  <button class="b" id="full" title="Pantalla completa"><svg viewBox="0 0 24 24"><path id="fulli" d="M7 14H5v5h5v-2H7zm-2-4h2V7h3V5H5zm12 7h-3v2h5v-5h-2zM14 5v2h3v3h2V5z"/></svg></button>
  <button class="b" id="pop" title="Ventana emergente"><svg viewBox="0 0 24 24"><path d="M19 7h-8v6h8zm2-4H3a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h18a2 2 0 0 0 2-2V5a2 2 0 0 0-2-2zm0 16H3V5h18z"/></svg></button>
  <div id="mid">
    <button class="b" id="prev" title="Anterior"><svg viewBox="0 0 24 24"><path d="M6 6h2v12H6zm3.5 6 8.5 6V6z"/></svg></button>
    <button class="b big" id="pp" title="Reproducir"><svg viewBox="0 0 24 24"><path id="ppi" d="M8 5v14l11-7z"/></svg></button>
    <button class="b" id="next" title="Siguiente"><svg viewBox="0 0 24 24"><path d="m6 18 8.5-6L6 6zM16 6v12h2V6z"/></svg></button>
  </div>
  <div id="bar" class="b" style="border-radius:3px;width:auto;height:5px;background:rgba(255,255,255,.3)"><div id="fill"></div></div>
  <div id="cclabel"></div>
</div>
<div id="grip" title="Agrandar"><svg viewBox="0 0 24 24"><path d="M21 12 12 21M21 17 17 21" stroke="#fff" stroke-width="2" fill="none" stroke-linecap="round"/></svg></div>
<script src="https://www.youtube.com/iframe_api"></script>
<script>
  var note = '', player = null, seq = -1, vid = '', mini = false, subsInVideo = false, lang = '', hideT = 0;
  var PLAY = 'M8 5v14l11-7z', PAUSE = 'M6 19h4V5H6zm8-14v14h4V5z';
  function q(id){ return document.getElementById(id); }
  function make(start){
    var vars = {autoplay:1, controls:0, disablekb:1, fs:0, rel:0, modestbranding:1, iv_load_policy:3, playsinline:1,
                origin: location.origin, widget_referrer: location.href, start: Math.floor(start||0), cc_load_policy: 0};
    if (subsInVideo && lang) { vars.cc_load_policy = 1; vars.cc_lang_pref = lang; vars.hl = lang; }
    q('wrap').innerHTML = '<div id="p"></div>';
    player = new YT.Player('p', {videoId: vid, playerVars: vars, host: 'https://www.youtube.com',
      events: {onReady: function(e){ sound(); e.target.playVideo(); if (!(subsInVideo && lang)) try { e.target.unloadModule('captions'); } catch(x){} ; watch(); },
               onStateChange: function(e){ if (e.data === 1) sound(); state(e.data); },
               onError: function(e){ failed(e.data); }}});
  }
  // Siempre con sonido: YouTube a veces arranca en silencio si el navegador no deja sonar solo.
  function sound(){ try { if (player.isMuted()) player.unMute(); if (player.getVolume() < 5) player.setVolume(100); } catch(x){} }
  // Si a los 3 segundos no arrancó (el navegador lo frenó), se muestra el botón grande de reproducir.
  var watchT = 0;
  function watch(){
    clearTimeout(watchT);
    watchT = setTimeout(function(){
      try { var s = player.getPlayerState(); if (s !== 1 && s !== 3 && s !== 0) { player.playVideo(); setTimeout(function(){ try { var s2 = player.getPlayerState(); if (s2 !== 1 && s2 !== 3) { note = 'Toca para reproducir'; q('paused').style.display = 'flex'; } } catch(x){} }, 1500); } } catch(x){}
    }, 3000);
  }
  // Videos que YouTube no deja ver fuera de su página: se avisa y se pasa al siguiente.
  function failed(code){
    note = 'Este video no se puede ver aquí. Pasando al siguiente…';
    q('paused').style.display = 'flex';
    setTimeout(function(){ fetch('/siguiente').catch(function(){}); }, 2500);
  }
  function state(s){
    document.body.classList.toggle('stopped', s !== 1 && s !== 3);
    if (s === 1) note = '';
    var p = (s !== 1 && s !== 3);
    q('ppi').setAttribute('d', p ? PLAY : PAUSE);
    q('pp').title = p ? 'Reproducir' : 'Pausa';
    // En pausa se tapa el video: así no salen las sugerencias de YouTube.
    q('paused').style.display = (s === 2) ? 'flex' : 'none';
    if (s === 0) fetch('/t?fin=1&p=1').catch(function(){});
  }
  function onYouTubeIframeAPIReady(){ poll(); }
  tick();
  function poll(){
    fetch('/estado').then(function(r){ return r.json(); }).then(function(s){
      mini = s.flotante; document.body.classList.toggle('mini', mini);
      q('back').title = mini ? 'Volver a la app' : (s.grande ? 'Salir de pantalla completa' : 'Cerrar video');
      q('fulli').setAttribute('d', s.grande ? 'M5 16h3v3h2v-5H5zm3-8H5v2h5V5H8zm6 11h2v-3h3v-2h-5zm2-11V5h-2v5h5V8z' : 'M7 14H5v5h5v-2H7zm-2-4h2V7h3V5H5zm12 7h-3v2h5v-5h-2zM14 5v2h3v3h2V5z');
      q('full').title = s.grande ? 'Salir de pantalla completa' : 'Pantalla completa';
      q('back').innerHTML = (!mini && !s.grande) ? '<svg viewBox="0 0 24 24"><path d="M19 6.4 17.6 5 12 10.6 6.4 5 5 6.4 10.6 12 5 17.6 6.4 19 12 13.4 17.6 19 19 17.6 13.4 12z"/></svg>' : mini ? '<svg viewBox="0 0 24 24"><path d="M19 4H5a2 2 0 0 0-2 2v12a2 2 0 0 0 2 2h4v-2H5V8h14v10h-4v2h4a2 2 0 0 0 2-2V6a2 2 0 0 0-2-2zm-7 6-4 4h3v6h2v-6h3z"/></svg>'
                                 : '<svg viewBox="0 0 24 24"><path d="M20 11H7.8l5.6-5.6L12 4l-8 8 8 8 1.4-1.4L7.8 13H20z"/></svg>';
      q('prev').classList.toggle('off', !s.prev); q('next').classList.toggle('off', !s.next);
      q('pt').textContent = note;
      document.title = 'Crece TV';
      var needRemake = (s.subsInVideo !== subsInVideo) || (s.subs !== lang);
      subsInVideo = s.subsInVideo; lang = s.subs;
      if (s.seq !== seq) {
        seq = s.seq;
        if (s.id && s.id !== vid) {
          vid = s.id;
          if (player && player.loadVideoById && !needRemake) { player.loadVideoById(vid); sound(); watch(); } else make(0);
        } else if (s.id && needRemake && player) {
          var t = 0; try { t = player.getCurrentTime(); } catch(x){}
          try { player.destroy(); } catch(x){}
          make(t);
        } else if (!s.id && player) { vid = ''; try { player.stopVideo(); } catch(x){} }
      }
    }).catch(function(){}).then(function(){ setTimeout(poll, 500); });
  }
  // Le cuenta a la app en qué segundo va (para los subtítulos de abajo) y mueve la barra.
  function tick(){
    try {
      if (player && player.getCurrentTime) {
        var t = player.getCurrentTime(), d = player.getDuration() || 0, st = player.getPlayerState();
        q('fill').style.width = d ? (100 * t / d) + '%' : '0';
        fetch('/t?t=' + t.toFixed(2) + '&p=' + ((st === 1 || st === 3) ? 0 : 1) + frame()).catch(function(){});
      } else fetch('/t?p=1' + frame()).catch(function(){});
    } catch(x){}
    setTimeout(tick, 400);
  }
  // Cuánto mide la barra de título de Edge, para que la app la esconda.
  function frame(){
    var side = Math.max(0, (window.outerWidth - window.innerWidth) / 2);
    var top = Math.max(0, window.outerHeight - window.innerHeight - side);
    return '&cap=' + top.toFixed(1) + '&side=' + side.toFixed(1);
  }
  function show(){ q('ui').classList.add('on'); clearTimeout(hideT); hideT = setTimeout(function(){ q('ui').classList.remove('on'); }, 2600); }
  document.addEventListener('mousemove', show);
  document.addEventListener('mouseleave', function(){ q('ui').classList.remove('on'); });
  function toggle(){ try { var s = player.getPlayerState(); if (s === 1 || s === 3) player.pauseVideo(); else { sound(); player.playVideo(); } } catch(x){} }
  q('pp').onclick = toggle;
  q('prev').onclick = function(){ fetch('/anterior'); };
  q('next').onclick = function(){ fetch('/siguiente'); };
  q('back').onclick = function(){ fetch('/volver'); };
  q('pop').onclick = function(){ fetch('/flotante'); };
  q('full').onclick = function(){ fetch('/grande'); };
  q('cover').addEventListener('dblclick', function(){ if (!mini) fetch('/grande'); });
  q('cc').onclick = function(){
    var nx = lang === '' ? 'es' : (lang === 'es' ? 'en' : '');
    fetch('/subs?l=' + nx);
    q('cclabel').textContent = nx === 'es' ? 'Subtítulos: español' : (nx === 'en' ? 'Subtítulos: inglés' : 'Subtítulos: apagados');
    q('cclabel').style.display = 'block'; setTimeout(function(){ q('cclabel').style.display = 'none'; }, 1800);
  };
  q('bar').onclick = function(e){
    var r = this.getBoundingClientRect();
    try { player.seekTo(player.getDuration() * (e.clientX - r.left) / r.width, true); } catch(x){}
  };
  // Clic en el video: pausa o reproduce. En la ventana emergente se arrastra para moverla; doble clic vuelve a la app.
  var drag = null;
  function startDrag(e, resize){
    if (!mini) return false;
    drag = {x: e.screenX, y: e.screenY, moved: false, resize: resize, busy: false};
    e.target.setPointerCapture(e.pointerId);
    fetch('/mover?s=1');
    return true;
  }
  function onMove(e){
    if (!drag) return;
    var dpr = window.devicePixelRatio || 1;
    var dx = (e.screenX - drag.x) * dpr, dy = (e.screenY - drag.y) * dpr;
    if (Math.abs(dx) + Math.abs(dy) > 4) drag.moved = true;
    if (!drag.moved || drag.busy) return;
    drag.busy = true;
    fetch('/mover?dx=' + dx + '&dy=' + dy + (drag.resize ? '&tam=1' : '')).catch(function(){}).then(function(){ if (drag) drag.busy = false; });
  }
  q('cover').addEventListener('pointerdown', function(e){ startDrag(e, false); });
  q('cover').addEventListener('pointermove', onMove);
  q('cover').addEventListener('pointerup', function(){ var d = drag; drag = null; if (!d || !d.moved) toggle(); });
  q('cover').addEventListener('dblclick', function(){ if (mini) fetch('/volver'); });
  q('grip').addEventListener('pointerdown', function(e){ startDrag(e, true); });
  q('grip').addEventListener('pointermove', onMove);
  q('grip').addEventListener('pointerup', function(){ drag = null; });
</script>
</body></html>"""
}
