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

    class Video(val id: String, val title: String, val channel: String, val thumb: String,
                val length: String = "", val views: String = "", val seconds: Int = 0)

    /** Ya no hace falta la sesión de Google: la búsqueda funciona sola. */
    val canSearch get() = true
    private val canApi get() = Google.youtubeKey.isNotBlank() || Google.signedIn

    /**
     * Busca videos. Primero sin cuenta (el buscador público de YouTube en modo restringido); si falla y hay
     * sesión de Google o clave de API, usa la API oficial con búsqueda segura estricta.
     * Nunca devuelve Shorts (menos de 3 minutos) ni títulos sexuales. [long] = solo más de 20 minutos.
     */
    fun search(query: String, long: Boolean = false, recent: Boolean = false): List<Video> {
        val found = try { searchPublic(query, long, recent) } catch (e: Exception) {
            Log.w("Crece TV: búsqueda pública falló: ${e.message}")
            if (!canApi) throw e
            searchApi(query, long)
        }
        return found.filter { !ExplicitText.isExplicit(it.title + " " + it.channel, Config.keywords) }
    }

    // ---------- Búsqueda pública (sin cuenta) ----------

    private const val CLIENT_VERSION = "2.20241126.01.00"

    private fun searchPublic(query: String, long: Boolean, recent: Boolean): List<Video> {
        // EgIQAQ = solo videos; EgQQARgC = videos de más de 20 minutos; CAISAhAB = solo videos, los más recientes primero.
        val params = when { recent -> "CAISAhAB"; long -> "EgQQARgC"; else -> "EgIQAQ%3D%3D" }
        val body = "{\"context\":{\"client\":{\"clientName\":\"WEB\",\"clientVersion\":\"$CLIENT_VERSION\",\"hl\":\"es\",\"gl\":\"CO\"}}," +
            "\"query\":${Json.quote(query)},\"params\":\"${java.net.URLDecoder.decode(params, "UTF-8")}\"}"
        val c = java.net.URI("https://www.youtube.com/youtubei/v1/search?prettyPrint=false").toURL().openConnection() as java.net.HttpURLConnection
        c.requestMethod = "POST"
        c.doOutput = true
        c.connectTimeout = 15000; c.readTimeout = 20000
        c.setRequestProperty("Content-Type", "application/json")
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36")
        c.setRequestProperty("X-YouTube-Client-Name", "1")
        c.setRequestProperty("X-YouTube-Client-Version", CLIENT_VERSION)
        // f2=8000000 = modo restringido de YouTube (además, el DNS de la app ya manda a restrict.youtube.com).
        c.setRequestProperty("Cookie", "PREF=f2=8000000&hl=es")
        c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        if (c.responseCode != 200) throw RuntimeException("YouTube respondió ${c.responseCode}")
        val text = c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        return parsePublic(text, long)
    }

    /** Lee los "videoRenderer" de la respuesta (los Shorts vienen en otros bloques y se ignoran). */
    fun parsePublic(text: String, long: Boolean = false): List<Video> {
        val out = mutableListOf<Video>()
        fun runs(o: Any?): String {
            val m = o as? Map<*, *> ?: return ""
            (m["simpleText"] as? String)?.let { return it }
            return (m["runs"] as? List<*>)?.joinToString("") { ((it as? Map<*, *>)?.get("text") as? String).orEmpty() }.orEmpty()
        }
        fun walk(o: Any?) {
            when (o) {
                is Map<*, *> -> {
                    val v = o["videoRenderer"] as? Map<*, *>
                    if (v != null) {
                        val id = v["videoId"] as? String
                        val length = runs(v["lengthText"])
                        val secs = seconds(length)
                        val minSecs = if (long) 20 * 60 else 3 * 60
                        if (id != null && secs >= minSecs)
                            out += Video(id, runs(v["title"]), runs(v["ownerText"]).ifBlank { runs(v["longBylineText"]) },
                                "https://i.ytimg.com/vi/$id/mqdefault.jpg", length,
                                listOf(runs(v["shortViewCountText"]).ifBlank { runs(v["viewCountText"]) }, runs(v["publishedTimeText"]))
                                    .filter { it.isNotBlank() }.joinToString(" · "), secs)
                    }
                    o.values.forEach { walk(it) }
                }
                is List<*> -> o.forEach { walk(it) }
            }
        }
        walk(Json.parse(text))
        return out.distinctBy { it.id }
    }

    /** "1:02:03" → 3723 segundos; vacío (en vivo) → 0. */
    fun seconds(length: String): Int =
        length.split(":").mapNotNull { it.trim().toIntOrNull() }.takeIf { it.isNotEmpty() && length.isNotBlank() }
            ?.fold(0) { acc, n -> acc * 60 + n } ?: 0

    // ---------- API oficial (con sesión de Google o clave) ----------

    private fun searchApi(query: String, long: Boolean): List<Video> {
        val params = "part=snippet&type=video&maxResults=24&safeSearch=strict&videoEmbeddable=true" +
            "&relevanceLanguage=es&videoDuration=${if (long) "long" else "medium"}&q=" + URLEncoder.encode(query, "UTF-8")
        val key = Google.youtubeKey
        val text = if (key.isNotBlank()) Google.get("https://www.googleapis.com/youtube/v3/search?$params&key=$key", null)
        else Google.get("https://www.googleapis.com/youtube/v3/search?$params", Google.accessToken())
        return parse(text)
    }

    private fun parse(text: String): List<Video> =
        text.split("\"youtube#searchResult\"").drop(1).mapNotNull { item ->
            val id = Google.json(item, "videoId") ?: return@mapNotNull null
            val title = Google.json(item, "title") ?: ""
            val channel = Google.json(item, "channelTitle") ?: ""
            Video(id, unescape(title), unescape(channel), "https://i.ytimg.com/vi/$id/mqdefault.jpg")
        }

    private fun unescape(s: String) = s.replace("\\\"", "\"").replace("&quot;", "\"").replace("&#39;", "'")
        .replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("\\u0026", "&")

    // ---------- Ver el video ----------

    private fun edge(): String? = listOfNotNull(System.getenv("ProgramFiles(x86)"), System.getenv("ProgramFiles"))
        .map { File(it, "Microsoft\\Edge\\Application\\msedge.exe") }.firstOrNull { it.exists() }?.absolutePath

    /**
     * Abre el video en una ventana flotante propia (Edge en modo app con la página del reproductor de Crece TV):
     * se puede mover y cambiar de tamaño, y no muestra la página de YouTube ni sus recomendaciones.
     */
    fun play(v: Video, area: java.awt.Rectangle? = null) {
        val url = Player.url(v)
        val edge = edge()
        if (!Win.isWindows || edge == null) { Win.openUrl(url); return }
        // Ventana flotante abajo a la derecha (o sobre Crece TV si es pequeña). Edge recuerda si la mueves.
        val screen = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
        val w = minOf(960, screen.width * 6 / 10); val h = w * 9 / 16 + 40
        val x = screen.x + screen.width - w - 40; val y = screen.y + screen.height - h - 60
        val place = "--window-position=$x,$y --window-size=$w,$h"
        // Perfil propio del reproductor: así su ventana guarda tamaño y lugar sin tocar el Edge normal.
        val profile = File(System.getenv("LOCALAPPDATA") ?: Config.dir.absolutePath, "VidaSaludable\\reproductor").absolutePath
        // La app corre como administrador: el video se abre como usuario normal.
        val cmd = File(Config.dir, "ver-video.cmd")
        cmd.writeText("@start \"\" \"$edge\" --app=\"$url\" --user-data-dir=\"$profile\" --no-first-run $place\r\n")
        Win.run("runas", "/trustlevel:0x20000", "cmd /c ${cmd.absolutePath}", timeoutSec = 15)
    }

    fun openOnYoutube(v: Video) = Win.openUrl("https://www.youtube.com/watch?v=${v.id}")
}
