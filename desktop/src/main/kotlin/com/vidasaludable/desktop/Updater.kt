package com.vidasaludable.desktop

import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.util.Properties

/**
 * Actualización sola: revisa las Releases de GitHub, baja el instalador nuevo de Windows y lo instala en
 * silencio (la app se cierra y vuelve a abrirse sola). Con el repositorio público no hace falta nada;
 * si vuelve a ser privado, se puede pegar un token de GitHub de solo lectura.
 */
object Updater {

    private const val REPO = "Mikeebox26/Vida-saludable"

    val current: String by lazy {
        Properties().apply { Updater::class.java.getResourceAsStream("/google.properties")?.use { load(it) } }
            .getProperty("version", "0.2.0")
    }

    @Volatile var status = ""
        private set

    fun start() {
        Thread({
            Thread.sleep(2 * 60_000)
            while (true) {
                if (Config.autoUpdate) try { check(install = true) } catch (e: Exception) { Log.w("actualizar: ${e.message}") }
                Thread.sleep(6 * 60 * 60_000L)
            }
        }, "actualizar").apply { isDaemon = true; start() }
    }

    private fun number(v: String) = v.trimStart('v').split('.').map { it.toIntOrNull() ?: 0 }

    private fun newer(a: String, b: String): Boolean {
        val x = number(a); val y = number(b)
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = (x.getOrElse(i) { 0 }) - (y.getOrElse(i) { 0 })
            if (d != 0) return d > 0
        }
        return false
    }

    /** Busca una versión nueva. Con [install] la baja e instala. Devuelve un mensaje para el usuario. */
    @Synchronized fun check(install: Boolean): String {
        status = "Buscando actualización…"
        val json = http("https://api.github.com/repos/$REPO/releases/latest", "application/vnd.github+json").readText()
        val tag = Google.json(json, "tag_name") ?: error("No se pudo leer la última versión.")
        if (!newer(tag, current)) return "Ya tienes la última versión ($current).".also { status = it }
        val asset = Regex("\"url\"\\s*:\\s*\"([^\"]*/releases/assets/\\d+)\"[^{}]*?\"name\"\\s*:\\s*\"(VidaSaludable-Windows-[^\"]+\\.exe)\"")
            .find(json) ?: error("La versión $tag no trae instalador de Windows.")
        if (!install) return "Hay una versión nueva: ${tag.trimStart('v')}.".also { status = it }
        status = "Bajando la versión ${tag.trimStart('v')}…"
        val file = File(Config.dir, asset.groupValues[2])
        http(asset.groupValues[1], "application/octet-stream").use { input -> file.outputStream().use { input.copyTo(it) } }
        if (file.length() < 5_000_000) { file.delete(); error("La descarga salió incompleta.") }
        Log.w("Instalando ${file.name}")
        status = "Instalando ${tag.trimStart('v')}… la app se cerrará y volverá a abrirse sola."
        Config.saveUsage()
        ProcessBuilder(file.absolutePath, "/VERYSILENT", "/SUPPRESSMSGBOXES", "/NORESTART", "/SP-").start()
        return status
    }

    /**
     * El botón "Buscar actualizaciones": revisa, y si hay una versión nueva pregunta y la instala aquí mismo
     * (sin abrir el navegador ni descargar nada a mano).
     */
    fun checkFromButton(parent: java.awt.Component?) {
        Thread {
            val found = try { check(install = false) } catch (e: Exception) { "No se pudo revisar: ${e.message}" }
            javax.swing.SwingUtilities.invokeLater {
                if (!found.startsWith("Hay una versión nueva")) {
                    javax.swing.JOptionPane.showMessageDialog(parent, found, "Actualizaciones", javax.swing.JOptionPane.INFORMATION_MESSAGE)
                    return@invokeLater
                }
                val ok = javax.swing.JOptionPane.showConfirmDialog(parent,
                    "$found\n¿La instalo ahora? La app se cierra un momento y vuelve a abrirse sola.",
                    "Actualizaciones", javax.swing.JOptionPane.YES_NO_OPTION)
                if (ok != javax.swing.JOptionPane.YES_OPTION) return@invokeLater
                Thread {
                    val msg = try { check(install = true) } catch (e: Exception) { "No se pudo instalar: ${e.message}" }
                    javax.swing.SwingUtilities.invokeLater { javax.swing.JOptionPane.showMessageDialog(parent, msg) }
                }.apply { isDaemon = true; start() }
            }
        }.apply { isDaemon = true; start() }
    }

    /** GET a GitHub con el token (sin reenviarlo al servidor de descargas al que GitHub redirige). */
    private fun http(url: String, accept: String): java.io.InputStream {
        var target = url
        var withToken = true
        repeat(5) {
            val c = URI(target).toURL().openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.connectTimeout = 15000; c.readTimeout = 60000
            c.setRequestProperty("Accept", accept)
            c.setRequestProperty("User-Agent", "VidaSaludable")
            if (withToken && Config.githubToken.isNotBlank()) c.setRequestProperty("Authorization", "Bearer ${Config.githubToken}")
            when (val code = c.responseCode) {
                in 200..299 -> return c.inputStream
                301, 302, 303, 307, 308 -> { target = c.getHeaderField("Location"); withToken = false }
                401, 403, 404 -> error(
                    if (Config.githubToken.isBlank()) "No se pudo leer GitHub: si el repositorio es privado, pega un token de solo lectura."
                    else "GitHub no aceptó el token ($code). Revisa que tenga permiso de lectura de Contents."
                )
                else -> error("GitHub respondió $code")
            }
        }
        error("Demasiadas redirecciones.")
    }

    private fun java.io.InputStream.readText() = use { String(it.readAllBytes(), Charsets.UTF_8) }
}
