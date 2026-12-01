package com.vidasaludable.desktop

import com.vidasaludable.app.Blocklist
import com.vidasaludable.app.ExplicitText
import java.io.File
import java.net.URLEncoder

/**
 * Abre búsquedas y páginas en el navegador (Brave, Chrome o Edge) para el asistente.
 * Respeta los mismos filtros que todo Vida Saludable: nada sexual, sitios bloqueados no, SafeSearch siempre
 * y, en modo investigación, nada de entretenimiento.
 */
object Browser {

    private fun env(name: String) = System.getenv(name).orEmpty()

    private val PATHS = mapOf(
        "brave" to listOf("BraveSoftware\\Brave-Browser\\Application\\brave.exe"),
        "chrome" to listOf("Google\\Chrome\\Application\\chrome.exe"),
        "edge" to listOf("Microsoft\\Edge\\Application\\msedge.exe"),
    )

    /** Ruta del navegador pedido ("brave", "chrome", "edge"), o null si no está instalado. */
    fun find(name: String): File? {
        val key = when {
            name.contains("brave", true) -> "brave"
            name.contains("chrome", true) || name.contains("google", true) -> "chrome"
            name.contains("edge", true) -> "edge"
            else -> return null
        }
        val roots = listOf(env("ProgramFiles"), env("ProgramFiles(x86)"), env("LOCALAPPDATA")).filter { it.isNotBlank() }
        return PATHS[key].orEmpty().flatMap { rel -> roots.map { File(it, rel) } }.firstOrNull { it.isFile }
    }

    /** El navegador que pidió la persona; si no pidió uno (o no está), se usa el predeterminado de Windows. */
    private fun pick(name: String): File? = if (name.isBlank()) null else find(name)

    /** ¿Por qué no se puede abrir esta dirección? null si se puede. */
    fun blockReason(url: String): String? {
        if (!Config.protectionOn) return null
        if (Blocklist.isBlockedUrl(url, Config.keywords)) return "Esa página está bloqueada por Vida Saludable."
        val host = url.lowercase().substringAfter("://").substringBefore('/').substringBefore('?').substringBefore(':').removePrefix("www.")
        if (Config.blockedSites.any { host == it || host.endsWith(".$it") }) return "Esa página está en tus sitios bloqueados."
        if (Config.researchMode && Blocklist.isEntertainment(host)) return "En modo investigación no se abren páginas de entretenimiento hasta la medianoche."
        return null
    }

    /** Busca en Google (con SafeSearch) en el navegador. Devuelve qué pasó, para la IA. */
    fun search(query: String, browser: String = ""): String {
        val q = query.trim()
        if (q.isEmpty()) return "Falta qué buscar."
        if (Config.protectionOn && ExplicitText.isExplicit(q, Config.keywords)) return "Esa búsqueda está bloqueada por Vida Saludable."
        val url = "https://www.google.com/search?safe=active&hl=es&q=" + URLEncoder.encode(q, Charsets.UTF_8)
        return open(url, browser, "Busqué “$q”")
    }

    /** Abre una página. Devuelve qué pasó, para la IA. */
    fun openPage(raw: String, browser: String = ""): String {
        var url = raw.trim()
        if (url.isEmpty()) return "Falta la dirección."
        if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) url = "https://$url"
        blockReason(url)?.let { return it }
        return open(url, browser, "Abrí $url")
    }

    private fun open(url: String, browser: String, done: String): String {
        val exe = pick(browser)
        if (!Win.isWindows) { Win.openUrl(url); return "$done en el navegador." }
        if (exe == null) {
            Win.openUrl(url)
            val missing = if (browser.isNotBlank() && !browser.contains("predeterminado", true)) " ($browser no está instalado)" else ""
            return "$done en el navegador predeterminado$missing."
        }
        return try {
            // La app corre como administrador: el navegador se abre a través del Explorador para que quede
            // como un programa normal del usuario (un navegador con permisos de administrador da problemas).
            val cmd = File(Config.dir, "abrir-navegador.cmd")
            val safeUrl = url.replace("%", "%%").replace("\"", "%%22")
            cmd.writeText("@start \"\" \"${exe.absolutePath}\" \"$safeUrl\"\r\n", Charsets.UTF_8)
            ProcessBuilder("explorer.exe", cmd.absolutePath).start()
            "$done en ${exe.nameWithoutExtension.replaceFirstChar { it.uppercase() }}."
        } catch (e: Exception) {
            Log.w("navegador: ${e.message}")
            Win.openUrl(url)
            "$done en el navegador predeterminado."
        }
    }
}
