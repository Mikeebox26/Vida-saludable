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
    fun subtitleNow(): String {
        val c = cues ?: return ""
        if (Config.subtitles.isBlank() || current == null) return ""
        val ms = timeMs + if (paused) 0 else (System.currentTimeMillis() - timeAt).coerceAtMost(1500)
        return Captions.at(c, ms)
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
                    Json.write(mapOf("seq" to seq, "id" to v?.id.orEmpty(), "title" to v?.title.orEmpty(), "flotante" to floating,
                        "subs" to Config.subtitles, "subsInVideo" to subsInVideo, "prev" to (i > 0), "next" to (i >= 0 && i < list.size - 1)))
                }
                "/t" -> {
                    q["t"]?.toDoubleOrNull()?.let { timeMs = (it * 1000).toLong(); timeAt = System.currentTimeMillis() }
                    paused = q["p"] == "1"
                    if (q["fin"] == "1") SwingUtilities.invokeLater { step(1) }
                    "ok"
                }
                "/subs" -> {
                    q["l"]?.takeIf { it in listOf("", "es", "en") }?.let { Config.subtitles = it; loadCaptions(); seq++ }
                    "ok"
                }
                "/flotante" -> { SwingUtilities.invokeLater { setFloating(!floating) }; "ok" }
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
        if (h != null && Win.isWindows && User32.INSTANCE.IsWindow(h)) {
            if (floating) User32.INSTANCE.ShowWindow(h, WinUser.SW_SHOW) else SwingUtilities.invokeLater { place() }
            return
        }
        val edge = edge()
        if (!Win.isWindows || edge == null) { Win.openUrl(url); return }
        val profile = File(System.getenv("LOCALAPPDATA") ?: Config.dir.absolutePath, "VidaSaludable\\reproductor").absolutePath
        // Se abre fuera de la pantalla y enseguida se mete dentro de Crece TV.
        val cmd = File(Config.dir, "ver-video.cmd")
        cmd.writeText("@start \"\" \"$edge\" --app=$url --user-data-dir=\"$profile\" --no-first-run --window-position=-3000,-3000 --window-size=960,580\r\n")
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
            // Si YouTube no dio el texto, que se vean dentro del video para no quedarse sin subtítulos.
            if (c == null) { subsInVideo = true; seq++ }
        }, "subtitulos").apply { isDaemon = true; start() }
    }

    /** "Volver" dentro de la app: se quita el video y se ven otra vez los resultados (la ventana queda lista). */
    fun back() {
        current = null; seq++
        cues = null; cuesFor = ""
        hwnd?.let { if (Win.isWindows && !floating) User32.INSTANCE.ShowWindow(it, WinUser.SW_HIDE) }
        onChange?.invoke()
        SubtitleBar.update()
    }

    /** Desde la ventana emergente: el video vuelve a la ventana de Crece TV. */
    private fun backToApp() {
        CreceWindow.open()
        SwingUtilities.invokeLater { setFloating(false) }
    }

    /** Cierra el reproductor. */
    fun close() {
        current = null; seq++
        cues = null; cuesFor = ""
        hwnd?.let { if (Win.isWindows) User32.INSTANCE.PostMessage(it, WinUser.WM_CLOSE, null, null) }
        hwnd = null; floating = false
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

    private var keepOnTop: javax.swing.Timer? = null

    /** Dentro de la app (false) o mini reproductor encima de todo, sin barra de título (true). */
    fun setFloating(on: Boolean, force: Boolean = false) {
        if (!Win.isWindows) return
        val h = hwnd ?: return
        val u = User32.INSTANCE
        if (!u.IsWindow(h)) { hwnd = null; current = null; floating = false; onChange?.invoke(); SubtitleBar.update(); return }
        if (on == floating && !force) return
        floating = on
        seq++
        val style = u.GetWindowLong(h, WinUser.GWL_STYLE)
        if (on) {
            u.SetParent(h, null)
            // Sin barra de título ni bordes: solo el video. Se mueve arrastrándolo y se agranda con la esquina.
            u.SetWindowLong(h, WinUser.GWL_STYLE, (style and WS_CHILD.inv() and WS_OVERLAPPEDWINDOW.inv()) or WS_POPUP or WS_VISIBLE)
            val r = GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
            val sc = scale()
            val w = (minOf(560, r.width / 3 + 80) * sc).toInt(); val hh = w * 9 / 16
            val x = ((r.x + r.width) * sc).toInt() - w - (24 * sc).toInt()
            val y = ((r.y + r.height) * sc).toInt() - hh - ((24 + SubtitleBar.HEIGHT) * sc).toInt()
            u.SetWindowPos(h, TOPMOST, x, y, w, hh, 0x0040 /* SHOWWINDOW */ or 0x0020 /* FRAMECHANGED */)
            // Siempre encima: se vuelve a poner arriba por si otro programa se puso encima.
            keepOnTop?.stop()
            keepOnTop = javax.swing.Timer(1500) {
                val hw = hwnd
                if (!floating || hw == null || !u.IsWindow(hw)) { (it.source as javax.swing.Timer).stop(); return@Timer }
                u.SetWindowPos(hw, TOPMOST, 0, 0, 0, 0, 0x0001 /* NOSIZE */ or 0x0002 /* NOMOVE */ or 0x0010 /* NOACTIVATE */)
                SubtitleBar.update()
            }.apply { start() }
        } else {
            keepOnTop?.stop()
            val parent = stage?.let { SwingUtilities.getWindowAncestor(it) }
            if (parent == null || !parent.isDisplayable) { setFloating(true, force = true); return }
            val ph = WinDef.HWND(Native.getComponentPointer(parent))
            u.SetWindowLong(h, WinUser.GWL_STYLE, (style and WS_OVERLAPPEDWINDOW.inv() and WS_POPUP.inv()) or WS_CHILD or WS_VISIBLE)
            u.SetParent(h, ph)
            place()
        }
        onChange?.invoke()
        SubtitleBar.update()
    }

    private fun scale() = GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice.defaultConfiguration.defaultTransform.scaleX

    // Arrastrar el mini reproductor: la página manda cuánto se movió el ratón desde que se apretó.
    private var dragFrom: WinDef.RECT? = null

    private fun move(q: Map<String, String>) {
        if (!Win.isWindows || !floating) return
        val h = hwnd ?: return
        val u = User32.INSTANCE
        if (q["s"] == "1") { dragFrom = WinDef.RECT().also { u.GetWindowRect(h, it) }; return }
        val r = dragFrom ?: return
        val dx = q["dx"]?.toDoubleOrNull()?.toInt() ?: 0
        val dy = q["dy"]?.toDoubleOrNull()?.toInt() ?: 0
        if (q["tam"] == "1") {
            // Agrandar con la esquina, siempre en 16:9.
            val w = (r.right - r.left + dx).coerceIn((320 * scale()).toInt(), (1600 * scale()).toInt())
            u.SetWindowPos(h, TOPMOST, 0, 0, w, w * 9 / 16, 0x0002 /* NOMOVE */ or 0x0010 /* NOACTIVATE */)
        } else {
            u.SetWindowPos(h, TOPMOST, r.left + dx, r.top + dy, 0, 0, 0x0001 /* NOSIZE */ or 0x0010 /* NOACTIVATE */)
        }
        SubtitleBar.update()
    }

    /** Ajusta el reproductor al lugar que le corresponde dentro de la ventana de Crece TV. */
    fun place() {
        if (!Win.isWindows || floating) return
        val h = hwnd ?: return
        val st = stage ?: return
        val win = SwingUtilities.getWindowAncestor(st) ?: return
        if (!st.isShowing || current == null) { User32.INSTANCE.ShowWindow(h, WinUser.SW_HIDE); return }
        val p = SwingUtilities.convertPoint(st, 0, 0, win)
        val sc = win.graphicsConfiguration.defaultTransform.scaleX
        val x = ((p.x - win.insets.left) * sc).toInt(); val y = ((p.y - win.insets.top) * sc).toInt()
        User32.INSTANCE.SetWindowPos(h, null, x, y, (st.width * sc).toInt(), (st.height * sc).toInt(),
            0x0004 /* NOZORDER */ or 0x0040 /* SHOWWINDOW */ or 0x0020 /* FRAMECHANGED */)
    }

    /** Dónde está el mini reproductor en la pantalla (en puntos de Java), o null si no está flotando. */
    fun floatingBounds(): java.awt.Rectangle? {
        if (!Win.isWindows || !floating) return null
        val h = hwnd ?: return null
        val r = WinDef.RECT()
        if (!User32.INSTANCE.GetWindowRect(h, r)) return null
        val sc = scale()
        return java.awt.Rectangle((r.left / sc).toInt(), (r.top / sc).toInt(), ((r.right - r.left) / sc).toInt(), ((r.bottom - r.top) / sc).toInt())
    }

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
  #paused{position:absolute;inset:0;background:rgba(0,0,0,.82);display:none;align-items:center;justify-content:center;flex-direction:column;gap:14px}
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
  #back{top:12px;left:12px} #pop{top:12px;right:12px} #cc{top:12px;right:64px}
  #mid{position:absolute;left:50%;top:50%;transform:translate(-50%,-50%);display:flex;gap:28px;align-items:center}
  #mid .b{position:static}
  #bar{position:absolute;left:16px;right:16px;bottom:14px;height:5px;background:rgba(255,255,255,.3);border-radius:3px;cursor:pointer}
  #fill{height:100%;width:0;background:#5fd39a;border-radius:3px}
  #grip{position:absolute;right:0;bottom:0;width:22px;height:22px;cursor:nwse-resize;display:none}
  #grip svg{width:22px;height:22px;fill:rgba(255,255,255,.7)}
  #cclabel{position:absolute;top:58px;right:52px;font-size:12px;background:rgba(0,0,0,.6);padding:3px 8px;border-radius:6px;display:none}
  body.mini #cc,body.mini #pop,body.mini #bar{display:none}
  body.mini #grip{display:block}
  body.mini .b{width:38px;height:38px} body.mini .b svg{width:21px;height:21px}
  body.mini .b.big{width:54px;height:54px} body.mini .b.big svg{width:30px;height:30px}
  body.mini #mid{gap:18px}
</style></head>
<body>
<div id="wrap"><div id="p"></div></div>
<div id="cover"></div>
<div id="paused"><button class="b big" id="play2" style="position:static;pointer-events:auto" title="Reproducir"><svg viewBox="0 0 24 24"><path d="M8 5v14l11-7z"/></svg></button><div class="t" id="pt"></div></div>
<div id="ui">
  <div class="shade top"></div><div class="shade bottom"></div>
  <button class="b" id="back" title="Volver"><svg viewBox="0 0 24 24"><path d="M20 11H7.8l5.6-5.6L12 4l-8 8 8 8 1.4-1.4L7.8 13H20z"/></svg></button>
  <button class="b" id="cc" title="Subtítulos"><svg viewBox="0 0 24 24"><path d="M19 4H5a2 2 0 0 0-2 2v12a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2V6a2 2 0 0 0-2-2zm-8 7H9.5v-.5h-2v3h2V13H11v1a1 1 0 0 1-1 1H7a1 1 0 0 1-1-1v-4a1 1 0 0 1 1-1h3a1 1 0 0 1 1 1zm7 0h-1.5v-.5h-2v3h2V13H18v1a1 1 0 0 1-1 1h-3a1 1 0 0 1-1-1v-4a1 1 0 0 1 1-1h3a1 1 0 0 1 1 1z"/></svg></button>
  <button class="b" id="pop" title="Ventana emergente"><svg viewBox="0 0 24 24"><path d="M19 7h-8v6h8zm2-4H3a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h18a2 2 0 0 0 2-2V5a2 2 0 0 0-2-2zm0 16H3V5h18z"/></svg></button>
  <div id="mid">
    <button class="b" id="prev" title="Anterior"><svg viewBox="0 0 24 24"><path d="M6 6h2v12H6zm3.5 6 8.5 6V6z"/></svg></button>
    <button class="b big" id="pp" title="Pausa"><svg viewBox="0 0 24 24"><path id="ppi" d="M6 19h4V5H6zm8-14v14h4V5z"/></svg></button>
    <button class="b" id="next" title="Siguiente"><svg viewBox="0 0 24 24"><path d="m6 18 8.5-6L6 6zM16 6v12h2V6z"/></svg></button>
  </div>
  <div id="bar" class="b" style="border-radius:3px;width:auto;height:5px;background:rgba(255,255,255,.3)"><div id="fill"></div></div>
  <div id="cclabel"></div>
</div>
<div id="grip" title="Agrandar"><svg viewBox="0 0 24 24"><path d="M21 12 12 21M21 17 17 21" stroke="#fff" stroke-width="2" fill="none" stroke-linecap="round"/></svg></div>
<script src="https://www.youtube.com/iframe_api"></script>
<script>
  var player = null, seq = -1, vid = '', mini = false, subsInVideo = false, lang = '', hideT = 0;
  var PLAY = 'M8 5v14l11-7z', PAUSE = 'M6 19h4V5H6zm8-14v14h4V5z';
  function q(id){ return document.getElementById(id); }
  function make(start){
    var vars = {autoplay:1, controls:0, disablekb:1, fs:0, rel:0, modestbranding:1, iv_load_policy:3, playsinline:1,
                origin: location.origin, widget_referrer: location.href, start: Math.floor(start||0), cc_load_policy: 0};
    if (subsInVideo && lang) { vars.cc_load_policy = 1; vars.cc_lang_pref = lang; vars.hl = lang; }
    q('wrap').innerHTML = '<div id="p"></div>';
    player = new YT.Player('p', {videoId: vid, playerVars: vars, host: 'https://www.youtube.com',
      events: {onReady: function(e){ e.target.playVideo(); if (!(subsInVideo && lang)) try { e.target.unloadModule('captions'); } catch(x){} },
               onStateChange: function(e){ state(e.data); }}});
  }
  function state(s){
    var p = (s !== 1 && s !== 3);
    q('ppi').setAttribute('d', p ? PLAY : PAUSE);
    q('pp').title = p ? 'Reproducir' : 'Pausa';
    // En pausa se tapa el video: así no salen las sugerencias de YouTube.
    q('paused').style.display = (s === 2) ? 'flex' : 'none';
    if (s === 0) fetch('/t?fin=1&p=1').catch(function(){});
  }
  function onYouTubeIframeAPIReady(){ poll(); tick(); }
  function poll(){
    fetch('/estado').then(function(r){ return r.json(); }).then(function(s){
      mini = s.flotante; document.body.classList.toggle('mini', mini);
      q('back').title = mini ? 'Volver a la app' : 'Volver a los videos';
      q('back').innerHTML = mini ? '<svg viewBox="0 0 24 24"><path d="M19 4H5a2 2 0 0 0-2 2v12a2 2 0 0 0 2 2h4v-2H5V8h14v10h-4v2h4a2 2 0 0 0 2-2V6a2 2 0 0 0-2-2zm-7 6-4 4h3v6h2v-6h3z"/></svg>'
                                 : '<svg viewBox="0 0 24 24"><path d="M20 11H7.8l5.6-5.6L12 4l-8 8 8 8 1.4-1.4L7.8 13H20z"/></svg>';
      q('prev').classList.toggle('off', !s.prev); q('next').classList.toggle('off', !s.next);
      q('pt').textContent = s.title || '';
      document.title = 'Crece TV';
      var needRemake = (s.subsInVideo !== subsInVideo) || (s.subs !== lang);
      subsInVideo = s.subsInVideo; lang = s.subs;
      if (s.seq !== seq) {
        seq = s.seq;
        if (s.id && s.id !== vid) {
          vid = s.id;
          if (player && player.loadVideoById && !needRemake) player.loadVideoById(vid); else make(0);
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
        fetch('/t?t=' + t.toFixed(2) + '&p=' + ((st === 1 || st === 3) ? 0 : 1)).catch(function(){});
      }
    } catch(x){}
    setTimeout(tick, 400);
  }
  function show(){ q('ui').classList.add('on'); clearTimeout(hideT); hideT = setTimeout(function(){ q('ui').classList.remove('on'); }, 2600); }
  document.addEventListener('mousemove', show);
  document.addEventListener('mouseleave', function(){ q('ui').classList.remove('on'); });
  function toggle(){ try { var s = player.getPlayerState(); if (s === 1 || s === 3) player.pauseVideo(); else player.playVideo(); } catch(x){} }
  q('pp').onclick = toggle; q('play2').onclick = toggle;
  q('prev').onclick = function(){ fetch('/anterior'); };
  q('next').onclick = function(){ fetch('/siguiente'); };
  q('back').onclick = function(){ fetch('/volver'); };
  q('pop').onclick = function(){ fetch('/flotante'); };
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
