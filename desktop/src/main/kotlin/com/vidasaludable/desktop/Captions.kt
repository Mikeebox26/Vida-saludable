package com.vidasaludable.desktop

import java.net.HttpURLConnection
import java.net.URI

/**
 * Subtítulos de Crece TV que se ven en el computador, fuera del video: la app baja el texto de los subtítulos
 * de YouTube (los del video o los automáticos, traducidos si hace falta) y los muestra debajo del reproductor.
 * Si YouTube no los entrega, el reproductor vuelve a mostrarlos dentro del video.
 */
object Captions {

    /** Una frase. [times] = cuándo empieza cada palabra (si YouTube lo da); si no, se reparten parejo. */
    class Cue(val start: Long, val end: Long, val text: String, val times: List<Long> = emptyList()) {
        val words: List<String> = text.split(' ').filter { it.isNotEmpty() }
        /** La palabra que se está diciendo en el segundo [ms]. */
        fun wordAt(ms: Long): Int {
            if (words.isEmpty()) return -1
            if (times.size == words.size) return times.indexOfLast { it <= ms }.coerceAtLeast(0)
            val span = (end - start).coerceAtLeast(1)
            return (((ms - start) * words.size) / span).toInt().coerceIn(0, words.size - 1)
        }
    }

    private val cache = mutableMapOf<String, List<Cue>?>()

    /** Subtítulos de un video en el idioma pedido ("es" o "en"), o null si no se pudieron conseguir. */
    @Synchronized fun load(id: String, lang: String): List<Cue>? {
        val key = "$id|$lang"
        if (key in cache) return cache[key]
        val out = try { fetch(id, lang) } catch (e: Exception) { Log.w("subtítulos $id: ${e.message}"); null }
        cache[key] = out
        if (cache.size > 40) cache.remove(cache.keys.first())
        return out
    }

    private class Track(val url: String, val lang: String, val auto: Boolean)

    private fun fetch(id: String, lang: String): List<Cue>? {
        for (tracks in listOf({ tracksFromPlayer(id) }, { tracksFromWatchPage(id) })) {
            val list = try { tracks() } catch (e: Exception) { Log.w("subtítulos (lista) $id: ${e.message}"); emptyList() }
            if (list.isEmpty()) continue
            // Primero los subtítulos hechos por personas en el idioma pedido, luego los automáticos, luego traducidos.
            val pick = list.firstOrNull { it.lang.startsWith(lang) && !it.auto }
                ?: list.firstOrNull { it.lang.startsWith(lang) }
            val url = when {
                pick != null -> pick.url
                else -> (list.firstOrNull { !it.auto } ?: list.first()).url + "&tlang=$lang"
            }
            val cues = try { parse(download(url.replace(Regex("&fmt=[^&]*"), "") + "&fmt=json3")) } catch (e: Exception) { Log.w("subtítulos (texto) $id: ${e.message}"); emptyList() }
            if (cues.isNotEmpty()) return cues
        }
        return null
    }

    private const val VR_VERSION = "1.62.27"

    /** La lista de subtítulos según el reproductor de YouTube para visores (no pide comprobaciones extra). */
    private fun tracksFromPlayer(id: String): List<Track> {
        val body = "{\"context\":{\"client\":{\"clientName\":\"ANDROID_VR\",\"clientVersion\":\"$VR_VERSION\",\"deviceMake\":\"Oculus\"," +
            "\"deviceModel\":\"Quest 3\",\"androidSdkVersion\":32,\"osName\":\"Android\",\"osVersion\":\"12L\",\"hl\":\"es\",\"gl\":\"CO\"}}," +
            "\"videoId\":${Json.quote(id)},\"contentCheckOk\":true,\"racyCheckOk\":false}"
        val c = URI("https://www.youtube.com/youtubei/v1/player?prettyPrint=false").toURL().openConnection() as HttpURLConnection
        c.requestMethod = "POST"; c.doOutput = true
        c.connectTimeout = 12000; c.readTimeout = 15000
        c.setRequestProperty("Content-Type", "application/json")
        c.setRequestProperty("User-Agent", "com.google.android.apps.youtube.vr.oculus/$VR_VERSION (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip")
        c.setRequestProperty("X-YouTube-Client-Name", "28")
        c.setRequestProperty("X-YouTube-Client-Version", VR_VERSION)
        c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        if (c.responseCode != 200) error("YouTube respondió ${c.responseCode}")
        return tracks(Json.parse(c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }))
    }

    /** Respaldo: la lista que trae la página del video. */
    private fun tracksFromWatchPage(id: String): List<Track> {
        val html = download("https://www.youtube.com/watch?v=$id&hl=es")
        val i = html.indexOf("\"captionTracks\":")
        if (i < 0) return emptyList()
        val start = html.indexOf('[', i)
        var depth = 0; var j = start
        while (j < html.length) {
            when (html[j]) { '[' -> depth++; ']' -> { depth--; if (depth == 0) break } }
            j++
        }
        return tracks(mapOf("captions" to mapOf("playerCaptionsTracklistRenderer" to mapOf("captionTracks" to Json.parse(html.substring(start, j + 1))))))
    }

    private fun tracks(root: Any?): List<Track> {
        val list = (((root as? Map<*, *>)?.get("captions") as? Map<*, *>)?.get("playerCaptionsTracklistRenderer") as? Map<*, *>)
            ?.get("captionTracks") as? List<*> ?: return emptyList()
        return list.mapNotNull { t ->
            val m = t as? Map<*, *> ?: return@mapNotNull null
            val url = m["baseUrl"] as? String ?: return@mapNotNull null
            Track(url.replace("\\u0026", "&"), m["languageCode"]?.toString().orEmpty(), m["kind"] == "asr")
        }
    }

    private fun download(url: String): String {
        val c = URI(url).toURL().openConnection() as HttpURLConnection
        c.connectTimeout = 12000; c.readTimeout = 15000
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36")
        c.setRequestProperty("Accept-Language", "es")
        c.setRequestProperty("Cookie", "PREF=f2=8000000&hl=es")
        if (c.responseCode != 200) error("YouTube respondió ${c.responseCode}")
        return c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    }

    /** Lee el formato json3 de YouTube (o el XML clásico, por si acaso). */
    fun parse(text: String): List<Cue> {
        val t = text.trim()
        if (t.isEmpty()) return emptyList()
        if (t.startsWith("{")) {
            val events = (Json.parse(t) as? Map<*, *>)?.get("events") as? List<*> ?: return emptyList()
            val cues = events.mapNotNull { e ->
                val m = e as? Map<*, *> ?: return@mapNotNull null
                val start = (m["tStartMs"] as? Number)?.toLong() ?: return@mapNotNull null
                val dur = (m["dDurationMs"] as? Number)?.toLong() ?: 0L
                val words = mutableListOf<String>(); val times = mutableListOf<Long>()
                var timed = false
                (m["segs"] as? List<*>).orEmpty().forEach { seg ->
                    val sm = seg as? Map<*, *> ?: return@forEach
                    val off = (sm["tOffsetMs"] as? Number)?.toLong()
                    if (off != null) timed = true
                    (sm["utf8"] as? String).orEmpty().split(Regex("\\s+")).filter { it.isNotEmpty() }.forEach { words += it; times += start + (off ?: 0L) }
                }
                if (words.isEmpty()) null else Cue(start, start + dur, words.joinToString(" "), if (timed) times else emptyList())
            }
            // Los automáticos se solapan: cada frase termina cuando empieza la siguiente.
            return cues.mapIndexed { i, c -> val next = cues.getOrNull(i + 1); if (next != null && next.start < c.end) Cue(c.start, next.start, c.text, c.times) else c }
        }
        val out = mutableListOf<Cue>()
        Regex("<text start=\"([\\d.]+)\"(?: dur=\"([\\d.]+)\")?[^>]*>(.*?)</text>", RegexOption.DOT_MATCHES_ALL).findAll(t).forEach {
            val s = (it.groupValues[1].toDouble() * 1000).toLong()
            val d = ((it.groupValues[2].ifEmpty { "2" }).toDouble() * 1000).toLong()
            out += Cue(s, s + d, unescape(it.groupValues[3]))
        }
        Regex("<p t=\"(\\d+)\"(?: d=\"(\\d+)\")?[^>]*>(.*?)</p>", RegexOption.DOT_MATCHES_ALL).findAll(t).forEach {
            val s = it.groupValues[1].toLong()
            out += Cue(s, s + (it.groupValues[2].ifEmpty { "2000" }).toLong(), unescape(it.groupValues[3].replace(Regex("<[^>]+>"), "")))
        }
        return out.filter { it.text.isNotBlank() }
    }

    private fun unescape(s: String) = s.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
        .replace("&#39;", "'").replace(Regex("&#(\\d+);")) { it.groupValues[1].toInt().toChar().toString() }.replace('\n', ' ').trim()

    /** El texto que toca en el segundo [ms] (vacío si no hay). */
    fun at(cues: List<Cue>, ms: Long): String = cueAt(cues, ms)?.text.orEmpty()

    /** La frase que toca en el segundo [ms], o null. */
    fun cueAt(cues: List<Cue>, ms: Long): Cue? {
        var lo = 0; var hi = cues.size - 1
        while (lo <= hi) {
            val mid = (lo + hi) / 2
            val c = cues[mid]
            when {
                ms < c.start -> hi = mid - 1
                ms >= c.end -> lo = mid + 1
                else -> return c
            }
        }
        return null
    }
}
