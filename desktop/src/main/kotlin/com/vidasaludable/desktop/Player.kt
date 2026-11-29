package com.vidasaludable.desktop

import com.sun.net.httpserver.HttpServer
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Reproductor propio de Crece TV. YouTube da "error 153" cuando el video se abre suelto, sin una página que lo
 * contenga. Por eso la app sirve su propia página en 127.0.0.1 (solo este computador la ve) con el video
 * incrustado, el título "Crece TV" y un selector de subtítulos que se ven encima del video, abajo.
 */
object Player {

    @Volatile private var port = 0
    private val ID = Regex("^[A-Za-z0-9_-]{11}$")

    @Synchronized private fun start(): Int {
        if (port != 0) return port
        val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        server.createContext("/") { ex ->
            val q = (ex.requestURI.rawQuery ?: "").split('&').mapNotNull {
                val i = it.indexOf('='); if (i < 0) null else it.substring(0, i) to URLDecoder.decode(it.substring(i + 1), "UTF-8")
            }.toMap()
            val id = q["v"].orEmpty()
            if (ex.requestURI.path == "/subs") q["l"]?.takeIf { it in listOf("", "es", "en") }?.let { Config.subtitles = it }
            val body = if (ex.requestURI.path == "/ver" && ID.matches(id)) page(id, q["t"].orEmpty()) else "<h1>Crece TV</h1>"
            val bytes = body.toByteArray(Charsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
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

    fun url(v: YouTube.Video): String =
        "http://127.0.0.1:${start()}/ver?v=${v.id}&t=" + URLEncoder.encode(v.title.take(120), "UTF-8")

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private fun page(id: String, title: String): String {
        val subs = Config.subtitles
        fun opt(v: String, label: String) = "<option value=\"$v\"${if (v == subs) " selected" else ""}>$label</option>"
        return """<!doctype html>
<html lang="es"><head><meta charset="utf-8"><meta name="referrer" content="strict-origin-when-cross-origin">
<title>Crece TV · ${esc(title)}</title>
<style>
  html,body{margin:0;height:100%;background:#0f1720;color:#e8eef3;font-family:"Segoe UI",sans-serif;overflow:hidden}
  #bar{height:40px;display:flex;align-items:center;gap:12px;padding:0 12px;background:#13202b;font-size:14px}
  #bar b{color:#5fd39a;white-space:nowrap}
  #bar span{flex:1;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;opacity:.85}
  select{background:#1d2e3b;color:#e8eef3;border:1px solid #2d4456;border-radius:8px;padding:4px 8px;font-size:13px}
  #wrap{position:absolute;top:40px;left:0;right:0;bottom:0}
  #wrap iframe,#p{width:100%;height:100%;border:0}
</style></head>
<body>
<div id="bar"><b>Crece TV</b><span>${esc(title)}</span>
  <label>Subtítulos
    <select id="cc">${opt("", "Apagados")}${opt("es", "Español")}${opt("en", "Inglés")}</select>
  </label>
</div>
<div id="wrap"><div id="p"></div></div>
<script src="https://www.youtube.com/iframe_api"></script>
<script>
  var player, lang = ${Json.quote(subs)};
  function make(start){
    var vars = {autoplay:1, rel:0, modestbranding:1, iv_load_policy:3, playsinline:1, fs:1,
                origin: location.origin, widget_referrer: location.href, start: Math.floor(start||0)};
    if (lang) { vars.cc_load_policy = 1; vars.cc_lang_pref = lang; vars.hl = lang; }
    player = new YT.Player('p', {videoId: ${Json.quote(id)}, playerVars: vars, host: 'https://www.youtube.com',
      events: {onReady: function(e){ e.target.playVideo(); if (lang) try { e.target.setOption('captions','track',{languageCode:lang}); } catch(x){} }}});
  }
  function onYouTubeIframeAPIReady(){ make(0); }
  document.getElementById('cc').onchange = function(){
    lang = this.value;
    var t = 0; try { t = player.getCurrentTime(); } catch(x){}
    fetch('/subs?l=' + encodeURIComponent(lang)).catch(function(){});
    try { player.destroy(); } catch(x){}
    document.getElementById('wrap').innerHTML = '<div id="p"></div>';
    make(t);
  };
</script>
</body></html>"""
    }
}
