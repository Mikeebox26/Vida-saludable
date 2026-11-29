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
        "bangbros.com", "realitykings.com", "naughtyamerica.com", "mofos.com", "teamskeet.com", "hclips.com",
        "hotmovs.com", "upornia.com", "nuvid.com", "anysex.com", "fapster.xxx", "redgifs.com", "e621.net",
        "gelbooru.com", "danbooru.donmai.us", "sankakucomplex.com", "hentaigasm.com", "hitomi.la", "luscious.net",
        // Citas y "chat de amor".
        "tinder.com", "gotinder.com", "bumble.com", "badoo.com", "tantanapp.com", "hily.com", "lovoo.com",
        "skout.com", "tagged.com", "meetic.com", "okcupid.com", "pof.com", "plentyoffish.com", "zoosk.com",
        "azarlive.com", "chamet.live", "livu.me", "holla.world", "tango.me", "meetme.com", "grindr.com",
        "jaumo.com", "happn.com", "mocospace.com", "chatroulette.com", "omegle.com", "ome.tv", "chatrandom.com",
        "camsurf.com", "emeraldchat.com", "monkey.app", "shagle.com", "coomeet.com",
        "hinge.co", "chamet.com", "livu.app", "joi.live", "michat.sg", "tumile.me", "holla.app", "paltalk.com",
        "yubo.live", "boo.world", "taimi.com", "feeld.co", "hily.app", "sweetmeet.app", "livchat.app", "bigo.tv",
        // Préstamos rápidos.
        "rapicredit.com", "juanchotepresta.com", "kredicity.com",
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
        "milf", "nudes", "escort", "hentai", "xvideos", "onlyfan", "nsfw", "camgirl", "sexcam", "stripchat",
    )

    /**
     * Redes de anuncios emergentes (pop-ups, pop-unders y "push") que casi siempre muestran contenido +18
     * o llevan a sitios para adultos. No es un bloqueador de anuncios general: solo estas redes.
     */
    private val adultAdDomains = setOf(
        "exoclick.com", "exosrv.com", "exdynsrv.com", "realsrv.com", "trafficjunky.com", "trafficjunky.net",
        "juicyads.com", "ero-advertising.com", "plugrush.com", "trafficstars.com", "tsyndicate.com",
        "adxxx.com", "adultforce.com", "trafficfactory.biz", "twinred.com", "crakrevenue.com", "adspyglass.com",
        "popads.net", "popcash.net", "propellerads.com", "propellerclick.com", "onclickads.net", "onclkds.com",
        "clickadu.com", "hilltopads.net", "hilltopads.com", "admaven.com", "ad-maven.com", "galaksion.com",
        "richpush.co", "pushame.com", "adsterra.com", "a-ads.com", "popmyads.com", "popunder.net",
        "mgid-adult.com", "trafficshop.com", "magsrv.com", "pemsrv.com", "chaturbate-ads.com",
    )

    /** Sitios que agregó la persona (además de los de la app). Los pone cada app al arrancar. */
    @Volatile var userSites: Set<String> = emptySet()
        set(v) { field = v.map { normalizeSite(it) }.filter { it.isNotEmpty() }.toSet() }

    /** "https://www.Ejemplo.com/algo?x" → "ejemplo.com". */
    fun normalizeSite(raw: String): String = raw.trim().lowercase()
        .substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#').substringBefore(':')
        .removePrefix("www.").trimEnd('.')
        .takeIf { it.contains('.') && it.all { c -> c.isLetterOrDigit() || c == '.' || c == '-' } } ?: ""

    /** Dominios bloqueados (sin los servidores de DNS cifrado), para las reglas de los navegadores del computador. */
    val BLOCKED_SITES: List<String> get() = (blockedDomains.filter { !it.contains("dns") && it != "one.one.one.one" && it != "use-application-dns.net" } +
        adultAdDomains + userSites).distinct().sorted()

    fun isBlocked(host: String): Boolean {
        val h = host.lowercase().trimEnd('.')
        var d = h
        while (true) {
            if (d in blockedDomains || d in adultAdDomains || d in userSites) return true
            val i = d.indexOf('.')
            if (i < 0) break
            d = d.substring(i + 1)
        }
        return domainKeywords.any { h.contains(it) }
    }

    /** Entretenimiento: bloqueado en el navegador durante el modo investigación. */
    private val entertainmentDomains = setOf(
        "youtube.com", "youtu.be", "googlevideo.com", "ytimg.com", "youtube-nocookie.com", "youtubei.googleapis.com",
        "tiktok.com", "tiktokv.com", "tiktokcdn.com", "byteoversea.com", "musical.ly",
        "instagram.com", "cdninstagram.com", "facebook.com", "fbcdn.net", "fb.com", "messenger.com",
        "twitter.com", "x.com", "twimg.com", "reddit.com", "redd.it", "redditmedia.com", "pinterest.com",
        "snapchat.com", "tumblr.com", "threads.net", "kick.com", "twitch.tv", "ttvnw.net",
        "netflix.com", "nflxvideo.net", "disneyplus.com", "primevideo.com", "hbomax.com", "max.com",
        "spotify.com", "9gag.com", "kwai.com", "likee.video", "triller.co",
        "poki.com", "crazygames.com", "miniclip.com", "friv.com", "y8.com", "kongregate.com",
        "roblox.com", "rbxcdn.com", "itch.io", "armorgames.com", "coolmathgames.com", "addictinggames.com",
        "steampowered.com", "epicgames.com", "chess.com", "lichess.org",
    )

    private fun matchesAny(host: String, set: Set<String>): Boolean {
        var d = host.lowercase().trimEnd('.')
        while (true) {
            if (d in set) return true
            val i = d.indexOf('.')
            if (i < 0) return false
            d = d.substring(i + 1)
        }
    }
    /** Palabras de entretenimiento: en modo investigación no se pueden buscar ni abrir en el navegador. */
    val ENTERTAINMENT_WORDS = listOf(
        "youtube", "instagram", "tiktok", "facebook", "netflix", "twitch", "reddit", "twitter", "snapchat",
        "free fire", "freefire", "roblox", "minecraft", "fortnite", "juegos gratis", "jugar gratis", "play games",
        "series online", "peliculas online", "películas online", "ver anime", "memes", "reels", "shorts",
    )

    fun isEntertainment(host: String): Boolean {
        var d = host.lowercase().trimEnd('.')
        while (true) {
            if (d in entertainmentDomains) return true
            val i = d.indexOf('.')
            if (i < 0) return false
            d = d.substring(i + 1)
        }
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

    /**
     * Revisa una URL o lo que se escribió en la barra de direcciones: dominio prohibido o una búsqueda
     * sexual (ExplicitText entiende trucos como p0rn, s e x o, %20…).
     */
    fun isBlockedUrl(url: String, userKeywords: List<String>): Boolean {
        val u = url.lowercase().trim()
        val host = u.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore(':')
        if (host.contains('.') && !host.contains(' ') && isBlocked(host)) return true
        val looksLikeUrl = u.contains("://") || (host.contains('.') && !u.contains(' '))
        return ExplicitText.isExplicit(if (looksLikeUrl) ExplicitText.searchPartOfUrl(u) else u, userKeywords)
    }
}
