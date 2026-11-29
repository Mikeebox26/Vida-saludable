package com.vidasaludable.app

import java.net.HttpURLConnection
import java.net.URI

/**
 * Versiones nuevas en GitHub Releases, sin clave ni token: el repositorio es público.
 * Primero pregunta a la API; si GitHub limita las consultas (403/429), lee la redirección de
 * github.com/<repo>/releases/latest, que no tiene ese límite. Sirve igual al celular y al computador.
 */
object Releases {

    /** Etiqueta de la última versión publicada, por ejemplo "v0.2.99". */
    fun latestTag(repo: String, userAgent: String = "VidaSaludable"): String {
        try {
            val c = URI("https://api.github.com/repos/$repo/releases/latest").toURL().openConnection() as HttpURLConnection
            c.connectTimeout = 15000; c.readTimeout = 20000
            c.setRequestProperty("Accept", "application/vnd.github+json")
            c.setRequestProperty("User-Agent", userAgent)
            if (c.responseCode == 200) {
                val text = c.inputStream.bufferedReader().use { it.readText() }
                Regex("\"tag_name\"\\s*:\\s*\"([^\"]+)\"").find(text)?.groupValues?.get(1)?.let { return it }
            }
        } catch (_: Exception) {}
        // Respaldo sin límite: github.com redirige a /releases/tag/<etiqueta>.
        val c = URI("https://github.com/$repo/releases/latest").toURL().openConnection() as HttpURLConnection
        c.instanceFollowRedirects = false
        c.connectTimeout = 15000; c.readTimeout = 20000
        c.setRequestProperty("User-Agent", userAgent)
        val location = c.getHeaderField("Location") ?: error("GitHub respondió ${c.responseCode}")
        return location.substringAfter("/releases/tag/", "").substringBefore('?').ifBlank { error("No se encontró la última versión") }
    }

    /** Enlace público de descarga de un archivo de esa versión. */
    fun downloadUrl(repo: String, tag: String, file: String) = "https://github.com/$repo/releases/download/$tag/$file"

    /** "v0.2.99" → [0, 2, 99]. */
    fun numbers(v: String) = v.trimStart('v', 'V').split('.').map { it.toIntOrNull() ?: 0 }

    fun isNewer(tag: String, current: String): Boolean {
        val a = numbers(tag); val b = numbers(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val d = a.getOrElse(i) { 0 } - b.getOrElse(i) { 0 }
            if (d != 0) return d > 0
        }
        return false
    }
}
