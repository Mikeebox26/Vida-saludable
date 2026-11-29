package com.vidasaludable.desktop

import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.util.Properties

/**
 * Actualización sola: revisa las Releases de GitHub, baja el instalador nuevo de Windows y lo instala en
 * silencio (la app se cierra y vuelve a abrirse sola). El repositorio es público: no hace falta clave ni token.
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

    /** Busca una versión nueva (sin clave: el repositorio es público). Con [install] la baja e instala. */
    @Synchronized fun check(install: Boolean): String {
        status = "Buscando actualización…"
        val tag = com.vidasaludable.app.Releases.latestTag(REPO)
        val ver = tag.trimStart('v')
        if (!com.vidasaludable.app.Releases.isNewer(tag, current)) return "Ya tienes la última versión ($current).".also { status = it }
        if (!install) return "Hay una versión nueva: $ver.".also { status = it }
        status = "Bajando la versión $ver…"
        val name = "VidaSaludable-Windows-$ver.exe"
        val file = File(Config.dir, name)
        download(com.vidasaludable.app.Releases.downloadUrl(REPO, tag, name), file)
        if (file.length() < 5_000_000) { file.delete(); error("La descarga salió incompleta.") }
        Log.w("Instalando ${file.name}")
        status = "Instalando $ver… la app se cerrará y volverá a abrirse sola."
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

    /** Descarga pública de GitHub (sigue la redirección a su servidor de archivos). */
    private fun download(url: String, file: File) {
        var target = url
        repeat(6) {
            val c = URI(target).toURL().openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.connectTimeout = 15000; c.readTimeout = 60000
            c.setRequestProperty("User-Agent", "VidaSaludable")
            when (val code = c.responseCode) {
                in 200..299 -> { c.inputStream.use { input -> file.outputStream().use { input.copyTo(it) } }; return }
                301, 302, 303, 307, 308 -> target = c.getHeaderField("Location")
                else -> error("GitHub respondió $code al descargar")
            }
        }
        error("Demasiadas redirecciones.")
    }

}
