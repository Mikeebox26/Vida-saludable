package com.vidasaludable.desktop

import com.sun.jna.Native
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
 * incrustado y un selector de subtítulos que se ven encima del video, abajo.
 *
 * La página se muestra en una ventana de Edge en modo app que se mete DENTRO de la ventana de Crece TV
 * (como parte del programa). Con el botón "Ventana emergente" sale como ventana flotante encima de todo,
 * que se mueve y cambia de tamaño; con "Volver a la app" regresa.
 * Al cambiar de video no se abre otra ventana: la página pregunta a la app cuál es el video actual.
 */
object Player {

    @Volatile private var port = 0
    @Volatile private var current: YouTube.Video? = null
    @Volatile private var seq = 0
    @Volatile var floating = false
        private set

    /** La ventana de Crece TV la pone: dónde va el reproductor dentro de la app. */
    @Volatile var stage: Component? = null
    /** Avisa a la ventana de Crece TV que cambió el modo (dentro / flotante / cerrado). */
    @Volatile var onChange: (() -> Unit)? = null

    @Volatile private var hwnd: WinDef.HWND? = null

    val playing get() = current != null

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
                    Json.write(mapOf("seq" to seq, "id" to v?.id.orEmpty(), "title" to v?.title.orEmpty(), "flotante" to floating))
                }
                "/subs" -> { q["l"]?.takeIf { it in listOf("", "es", "en") }?.let { Config.subtitles = it }; "ok" }
                "/flotante" -> { SwingUtilities.invokeLater { setFloating(!floating) }; "ok" }
                else -> "<h1>Crece TV</h1>"
            }
            val bytes = body.toByteArray(Charsets.UTF_8)
            ex.responseHeaders.add("Content-Type", type)
            ex.responseHeaders.add("Referrer-Policy", "strict-origin-when-cross-origin")
            ex.responseHeaders.add("Cache-Control", "no-store")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        server.executor = null
        server.start()
        port = server.address.port
        return port
    }

    // ---------- Reproducir ----------

    private fun edge(): String? = listOfNotNull(System.getenv("ProgramFiles(x86)"), System.getenv("ProgramFiles"))
        .map { File(it, "Microsoft\\Edge\\Application\\msedge.exe") }.firstOrNull { it.exists() }?.absolutePath

    /** Pone el video. Si ya hay reproductor abierto, solo cambia el video (sin abrir otra ventana). */
    fun play(v: YouTube.Video) {
        val url = "http://127.0.0.1:${start()}/ver"
        current = v; seq++
        onChange?.invoke()
        val h = hwnd
        if (h != null && Win.isWindows && User32.INSTANCE.IsWindow(h)) { if (!floating) place(); return }
        val edge = edge()
        if (!Win.isWindows || edge == null) { Win.openUrl(url); return }
        val profile = File(System.getenv("LOCALAPPDATA") ?: Config.dir.absolutePath, "VidaSaludable\\reproductor").absolutePath
        // Se abre fuera de la pantalla y enseguida se mete dentro de Crece TV.
        val cmd = File(Config.dir, "ver-video.cmd")
        cmd.writeText("@start \"\" \"$edge\" --app=$url --user-data-dir=\"$profile\" --no-first-run --window-position=-3000,-3000 --window-size=960,580\r\n")
        Win.run("runas", "/trustlevel:0x20000", "cmd /c ${cmd.absolutePath}", timeoutSec = 15)
        Thread({ adopt() }, "reproductor").apply { isDaemon = true; start() }
    }

    /** Cierra el reproductor. */
    fun close() {
        current = null; seq++
        hwnd?.let { if (Win.isWindows) User32.INSTANCE.PostMessage(it, WinUser.WM_CLOSE, null, null) }
        hwnd = null; floating = false
        onChange?.invoke()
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

    /** Dentro de la app (false) o ventana emergente encima de todo (true). */
    fun setFloating(on: Boolean, force: Boolean = false) {
        if (!Win.isWindows) return
        val h = hwnd ?: return
        val u = User32.INSTANCE
        if (!u.IsWindow(h)) { hwnd = null; current = null; floating = false; onChange?.invoke(); return }
        if (on == floating && !force) return
        floating = on
        val style = u.GetWindowLong(h, WinUser.GWL_STYLE)
        if (on) {
            u.SetParent(h, null)
            u.SetWindowLong(h, WinUser.GWL_STYLE, (style and WS_CHILD.inv() and WS_POPUP.inv()) or WS_OVERLAPPEDWINDOW or WS_VISIBLE)
            val r = GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
            val sc = GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice.defaultConfiguration.defaultTransform.scaleX
            val w = (minOf(720, r.width / 2) * sc).toInt(); val hh = (w * 9 / 16 + 44 * sc).toInt()
            val x = ((r.x + r.width) * sc).toInt() - w - (24 * sc).toInt(); val y = ((r.y + r.height) * sc).toInt() - hh - (24 * sc).toInt()
            // HWND_TOPMOST: queda encima de los demás programas, como "imagen en imagen".
            u.SetWindowPos(h, WinDef.HWND(com.sun.jna.Pointer.createConstant(-1)), x, y, w, hh, 0x0040 /* SHOWWINDOW */ or 0x0020 /* FRAMECHANGED */)
        } else {
            val parent = stage?.let { SwingUtilities.getWindowAncestor(it) }
            if (parent == null || !parent.isDisplayable) { setFloating(true, force = true); return }
            val ph = WinDef.HWND(Native.getComponentPointer(parent))
            u.SetWindowLong(h, WinUser.GWL_STYLE, (style and WS_OVERLAPPEDWINDOW.inv() and WS_POPUP.inv()) or WS_CHILD or WS_VISIBLE)
            u.SetParent(h, ph)
            place()
        }
        onChange?.invoke()
    }

    /** Ajusta el reproductor al lugar que le corresponde dentro de la ventana de Crece TV. */
    fun place() {
        if (!Win.isWindows || floating) return
        val h = hwnd ?: return
        val st = stage ?: return
        val win = SwingUtilities.getWindowAncestor(st) ?: return
        if (!st.isShowing) return
        val p = SwingUtilities.convertPoint(st, 0, 0, win)
        val sc = win.graphicsConfiguration.defaultTransform.scaleX
        val x = ((p.x - win.insets.left) * sc).toInt(); val y = ((p.y - win.insets.top) * sc).toInt()
        User32.INSTANCE.SetWindowPos(h, null, x, y, (st.width * sc).toInt(), (st.height * sc).toInt(),
            0x0004 /* NOZORDER */ or 0x0040 /* SHOWWINDOW */ or 0x0020 /* FRAMECHANGED */)
    }

    // ---------- Página ----------

    private fun page(): String {
        val subs = Config.subtitles
        fun opt(v: String, label: String) = "<option value=\"$v\"${if (v == subs) " selected" else ""}>$label</option>"
        return """<!doctype html>
<html lang="es"><head><meta charset="utf-8"><meta name="referrer" content="strict-origin-when-cross-origin">
<title>Crece TV</title>
<style>
  html,body{margin:0;height:100%;background:#0f1720;color:#e8eef3;font-family:"Segoe UI",sans-serif;overflow:hidden}
  #bar{height:42px;display:flex;align-items:center;gap:10px;padding:0 12px;background:#13202b;font-size:14px}
  #bar b{color:#5fd39a;white-space:nowrap}
  #t{flex:1;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;opacity:.9}
  select,button{background:#1d2e3b;color:#e8eef3;border:1px solid #2d4456;border-radius:8px;padding:5px 10px;font-size:13px;font-family:inherit;cursor:pointer}
  button:hover{background:#27405a}
  #wrap{position:absolute;top:42px;left:0;right:0;bottom:0}
  #wrap iframe,#p{width:100%;height:100%;border:0}
</style></head>
<body>
<div id="bar"><b>Crece TV</b><span id="t"></span>
  <label>Subtítulos
    <select id="cc">${opt("", "Apagados")}${opt("es", "Español")}${opt("en", "Inglés")}</select>
  </label>
  <button id="pop" title="Sacar el video a una ventana que puedes mover y agrandar">&#x29C9; Ventana emergente</button>
</div>
<div id="wrap"><div id="p"></div></div>
<script src="https://www.youtube.com/iframe_api"></script>
<script>
  var player = null, lang = ${Json.quote(subs)}, seq = -1, vid = '', ready = false;
  function make(start){
    var vars = {autoplay:1, rel:0, modestbranding:1, iv_load_policy:3, playsinline:1, fs:1,
                origin: location.origin, widget_referrer: location.href, start: Math.floor(start||0)};
    if (lang) { vars.cc_load_policy = 1; vars.cc_lang_pref = lang; vars.hl = lang; }
    document.getElementById('wrap').innerHTML = '<div id="p"></div>';
    player = new YT.Player('p', {videoId: vid, playerVars: vars, host: 'https://www.youtube.com',
      events: {onReady: function(e){ e.target.playVideo(); if (lang) try { e.target.setOption('captions','track',{languageCode:lang}); } catch(x){} }}});
  }
  function onYouTubeIframeAPIReady(){ ready = true; poll(); }
  function poll(){
    fetch('/estado').then(function(r){ return r.json(); }).then(function(s){
      document.getElementById('pop').innerHTML = s.flotante ? '&#x21A9; Volver a la app' : '&#x29C9; Ventana emergente';
      if (s.seq !== seq) {
        seq = s.seq;
        document.getElementById('t').textContent = s.title;
        document.title = 'Crece TV' + (s.title ? ' · ' + s.title : '');
        if (s.id && s.id !== vid) {
          vid = s.id;
          if (player && player.loadVideoById) player.loadVideoById(vid); else make(0);
        } else if (!s.id && player) { try { player.stopVideo(); } catch(x){} }
      }
    }).catch(function(){}).then(function(){ setTimeout(poll, 600); });
  }
  document.getElementById('cc').onchange = function(){
    lang = this.value;
    var t = 0; try { t = player.getCurrentTime(); } catch(x){}
    fetch('/subs?l=' + encodeURIComponent(lang)).catch(function(){});
    try { player.destroy(); } catch(x){}
    make(t);
  };
  document.getElementById('pop').onclick = function(){ fetch('/flotante').catch(function(){}); };
</script>
</body></html>"""
    }
}
