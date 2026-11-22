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

    /** Servidores de anuncios de apps y juegos. Los anuncios dentro de los videos de YouTube no se pueden bloquear por aquí. */
    private val adServers = setOf(
        "doubleclick.net", "googlesyndication.com", "googleadservices.com", "adservice.google.com",
        "googletagservices.com", "pagead2.googlesyndication.com", "admob.com", "googleads.g.doubleclick.net",
        "unityads.unity3d.com", "applovin.com", "applvn.com", "vungle.com", "ironsrc.com", "ironsrc.mobi",
        "supersonicads.com", "adcolony.com", "chartboost.com", "inmobi.com", "mopub.com", "tapjoy.com",
        "startappservice.com", "adnxs.com", "criteo.com", "taboola.com", "outbrain.com", "pangle.io",
        "pangleglobal.com", "mintegral.com", "mintegral.net", "rayjump.com", "bigoad.com", "yandexadexchange.net",
        "ads.tiktok.com", "ads-api.tiktok.com", "an.facebook.com", "ads.youtube.com",
        // Más redes de anuncios dentro de apps y juegos.
        "amazon-adsystem.com", "aax.amazon-adsystem.com", "smaato.net", "fyber.com", "inner-active.mobi",
        "appnext.com", "moloco.com", "adsmoloco.com", "bidmachine.io", "liftoff.io", "liftoff-creatives.io",
        "pubmatic.com", "rubiconproject.com", "openx.net", "adsrvr.org", "media.net", "yieldmo.com",
        "mtgglobals.com", "mobvista.com", "adcolony.xyz", "supersonic.com", "is.com", "kidoz.net",
        "ogury.io", "presage.io", "hyprmx.com", "verve.com", "pubnative.net", "chartboost.cn",
        "ads.linkedin.com", "ads.pinterest.com", "ads-twitter.com", "ads.yahoo.com", "adserver.yahoo.com",
        "admob-cdn.com", "googleads4.g.doubleclick.net", "tpc.googlesyndication.com", "an.yandex.ru",
        "adfox.ru", "propellerads.com", "popads.net", "popcash.net", "exoclick.com", "juicyads.com",
        "trafficjunky.net", "adsterra.com", "hilltopads.net", "clickadu.com", "mgid.com", "revcontent.com",
    )

    fun isAdServer(host: String): Boolean = matchesAny(host, adServers) || isPopup(host)

    /** Redes que abren páginas emergentes, "popunders", redirecciones y avisos falsos de notificaciones. */
    private val popupServers = setOf(
        "propellerads.com", "propellerclick.com", "onclickads.net", "onclkds.com", "onclickalgo.com", "onclickperformance.com",
        "popads.net", "popcash.net", "popmyads.com", "popunder.net", "poptm.com", "adcash.com", "admaven.com",
        "ad-maven.com", "monetag.com", "galaksion.com", "clickadu.com", "hilltopads.net", "adsterra.com",
        "adsterratech.com", "highperformanceformat.com", "profitablegatecpm.com", "zeropark.com", "trafficstars.com",
        "tsyndicate.com", "realsrv.com", "exoclick.com", "exosrv.com", "juicyads.com", "trafficjunky.net",
        "richpush.co", "pushame.com", "push.house", "evadav.com", "megapu.sh", "pushground.com", "notix.io",
        "a-ads.com", "bebi.com", "adxpansion.com", "plugrush.com", "clickaine.com", "rtbpop.com", "adspyglass.com",
        "dolohen.com", "whitepark.biz", "bestoffersdirect.com", "go.oclasrv.com", "oclasrv.com", "ohrdsplu.com",
        "pemsrv.com", "displayvertising.com", "acint.net", "ad.plus", "aclib.net", "acscdn.com", "lnkfrm.com",
    )
    /** Palabras en el dominio que casi siempre son ventanas emergentes o redirecciones de anuncios. */
    private val popupHostWords = listOf("popunder", "popads", "popcash", "onclick", "clickadu", "adsterra", "propeller", "pushnotif")

    fun isPopup(host: String): Boolean {
        val h = host.lowercase().trimEnd('.')
        return matchesAny(h, popupServers) || popupHostWords.any { h.contains(it) }
    }

    private val DOMAIN_RE = Regex("^([a-z0-9-]+\\.)+[a-z]{2,}$")
    fun looksLikeDomain(t: String) = DOMAIN_RE.matches(t)

    /** Saca un dominio de un texto de anuncio ("www.ejemplo.com/oferta" -> "ejemplo.com"). */
    fun domainIn(text: String): String? {
        val m = Regex("([a-z0-9-]+\\.)+(com|net|org|co|app|io|me|info|xyz|club|online|site|shop|store|live|vip|top|mx|es|ar|pe|cl|br)\\b").find(text.lowercase()) ?: return null
        return m.value.removePrefix("www.").removePrefix("m.")
    }

    fun isUserBlocked(host: String, set: Set<String>) = set.isNotEmpty() && matchesAny(host, set)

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

    /** Revisa una URL (texto de la barra de direcciones). */
    fun isBlockedUrl(url: String, userKeywords: List<String>): Boolean {
        val u = url.lowercase()
        val host = u.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore(':')
        if (host.contains('.') && !host.contains(' ') && isBlocked(host)) return true
        return userKeywords.any { u.contains(it) }
    }
}
