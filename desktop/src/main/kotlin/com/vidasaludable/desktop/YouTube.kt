package com.vidasaludable.desktop

import com.vidasaludable.app.ExplicitText
import java.io.File
import java.net.URLEncoder

/**
 * YouTube sano: busca con la API oficial de YouTube (con la sesión de Google o una clave de API),
 * siempre con búsqueda segura estricta, solo videos de más de 4 minutos (sin Shorts) y quitando los
 * títulos sexuales con ExplicitText. Los videos se ven en una ventana limpia, sin la página de inicio de YouTube.
 */
object YouTube {

    class Video(val id: String, val title: String, val channel: String, val thumb: String)

    val canSearch get() = Google.youtubeKey.isNotBlank() || Google.signedIn

    /** [long] = más de 20 minutos; si no, entre 4 y 20 minutos. */
    fun search(query: String, long: Boolean = false): List<Video> {
        val params = "part=snippet&type=video&maxResults=24&safeSearch=strict&videoEmbeddable=true" +
            "&relevanceLanguage=es&videoDuration=${if (long) "long" else "medium"}&q=" + URLEncoder.encode(query, "UTF-8")
        val key = Google.youtubeKey
        val text = if (key.isNotBlank()) Google.get("https://www.googleapis.com/youtube/v3/search?$params&key=$key", null)
        else Google.get("https://www.googleapis.com/youtube/v3/search?$params", Google.accessToken())
        return parse(text).filter { !ExplicitText.isExplicit(it.title + " " + it.channel, Config.keywords) }
    }

    private fun parse(text: String): List<Video> =
        text.split("\"youtube#searchResult\"").drop(1).mapNotNull { item ->
            val id = Google.json(item, "videoId") ?: return@mapNotNull null
            val title = Google.json(item, "title") ?: ""
            val channel = Google.json(item, "channelTitle") ?: ""
            val thumb = Regex("\"medium\"\\s*:\\s*\\{\\s*\"url\"\\s*:\\s*\"([^\"]+)\"").find(item)?.groupValues?.get(1)
                ?: "https://i.ytimg.com/vi/$id/mqdefault.jpg"
            Video(id, unescape(title), unescape(channel), thumb)
        }

    private fun unescape(s: String) = s.replace("\\\"", "\"").replace("&quot;", "\"").replace("&#39;", "'")
        .replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("\\u0026", "&")

    // ---------- Ver el video ----------

    private fun edge(): String? = listOfNotNull(System.getenv("ProgramFiles(x86)"), System.getenv("ProgramFiles"))
        .map { File(it, "Microsoft\\Edge\\Application\\msedge.exe") }.firstOrNull { it.exists() }?.absolutePath

    /** Abre el video en una ventana limpia (Edge en modo app, sin barra ni recomendaciones de inicio). */
    fun play(v: Video) {
        val url = "https://www.youtube.com/embed/${v.id}?autoplay=1&rel=0&modestbranding=1"
        val edge = edge()
        if (!Win.isWindows || edge == null) { Win.openUrl("https://www.youtube.com/watch?v=${v.id}"); return }
        // La app corre como administrador: el video se abre como usuario normal.
        val cmd = File(Config.dir, "ver-video.cmd")
        cmd.writeText("@start \"\" \"$edge\" --app=\"$url\" --window-size=1100,680\r\n")
        Win.run("runas", "/trustlevel:0x20000", "cmd /c ${cmd.absolutePath}", timeoutSec = 15)
    }

    fun openOnYoutube(v: Video) = Win.openUrl("https://www.youtube.com/watch?v=${v.id}")
}
