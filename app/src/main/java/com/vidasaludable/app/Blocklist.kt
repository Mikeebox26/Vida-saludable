package com.vidasaludable.app

/**
 * Reglas de dominios. La lista local es la primera barrera; el DNS familiar de CleanBrowsing
 * (servidor de subida) bloquea además miles de sitios para adultos que no están aquí.
 */
object Blocklist {

    private val blockedDomains = setOf(
        "pornhub.com", "xvideos.com", "xnxx.com", "xhamster.com", "redtube.com", "youporn.com",
        "tube8.com", "spankbang.com", "eporner.com", "onlyfans.com", "fansly.com", "chaturbate.com",
        "stripchat.com", "bongacams.com", "livejasmin.com", "camsoda.com", "cam4.com", "myfreecams.com",
        "brazzers.com", "motherless.com", "erome.com", "rule34.xxx", "nhentai.net", "hanime.tv",
        "hentaihaven.xxx", "beeg.com", "porntrex.com", "txxx.com", "hqporner.com", "daftsex.com",
        "fapello.com", "thothub.to", "coomer.su", "kemono.su", "porn.com", "sex.com", "xxx.com",
        "efukt.com", "manyvids.com", "clips4sale.com", "imagefap.com", "literotica.com",
        "pornpics.com", "sxyprn.com", "noodlemagazine.com", "porndig.com", "tnaflix.com",
        "4tube.com", "porntube.com", "slutload.com", "drtuber.com", "sunporno.com", "fuq.com",
        "ixxx.com", "lobstertube.com", "pornone.com", "javhd.com", "javlibrary.com", "missav.com",
        // Servidores de DNS cifrado (DoH): si un navegador los usa, se salta el filtro.
        "dns.google", "dns.google.com", "cloudflare-dns.com", "mozilla.cloudflare-dns.com",
        "chrome.cloudflare-dns.com", "one.one.one.one", "dns.quad9.net", "dns9.quad9.net",
        "dns11.quad9.net", "doh.opendns.com", "dns.nextdns.io", "dns.adguard.com",
        "dns.adguard-dns.com", "doh.dns.sb", "dns.mullvad.net", "doh.mullvad.net",
        "doh.cleanbrowsing.org", "dns.controld.com", "freedns.controld.com",
        // Firefox: si este dominio no existe, desactiva su DNS cifrado automático.
        "use-application-dns.net",
    )

    /** Palabras que, dentro de un nombre de dominio, casi siempre indican contenido adulto. */
    private val domainKeywords = listOf(
        "porn", "xxx", "hentai", "xvideo", "xnxx", "xhamster", "redtube", "youporn", "onlyfans",
        "chaturbate", "brazzers", "stripchat", "bongacam", "livejasmin", "camsoda", "nsfw",
        "spankbang", "eporner", "fapello", "rule34", "nhentai", "hanime", "sexcam", "camgirl",
        "milf", "nudes", "escort",
    )

    fun isBlocked(host: String): Boolean {
        val h = host.lowercase().trimEnd('.')
        var d = h
        while (true) {
            if (d in blockedDomains) return true
            val i = d.indexOf('.')
            if (i < 0) break
            d = d.substring(i + 1)
        }
        return domainKeywords.any { h.contains(it) }
    }

    private val googleRegex = Regex("^(www\\.)?google\\.[a-z]{2,3}(\\.[a-z]{2})?$")

    private val youtubeHosts = setOf(
        "www.youtube.com", "youtube.com", "m.youtube.com", "youtubei.googleapis.com",
        "youtube.googleapis.com", "www.youtube-nocookie.com",
    )

    /**
     * Si el dominio debe pasar por su versión "segura", devuelve a qué nombre redirigirlo.
     * Google -> SafeSearch obligatorio, YouTube -> Modo restringido estricto, Bing -> estricto.
     */
    fun safeSearchTarget(host: String): String? {
        val h = host.lowercase().trimEnd('.')
        return when {
            googleRegex.matches(h) -> "forcesafesearch.google.com"
            h in youtubeHosts -> "restrict.youtube.com"
            h == "www.bing.com" || h == "bing.com" -> "strict.bing.com"
            h == "duckduckgo.com" || h == "www.duckduckgo.com" -> "safe.duckduckgo.com"
            else -> null
        }
    }

    /** Revisa una URL (texto de la barra de direcciones). */
    fun isBlockedUrl(url: String, userKeywords: List<String>): Boolean {
        val u = url.lowercase()
        val host = u.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore(':')
        if (host.contains('.') && !host.contains(' ') && isBlocked(host)) return true
        return userKeywords.any { u.contains(it) }
    }
}
