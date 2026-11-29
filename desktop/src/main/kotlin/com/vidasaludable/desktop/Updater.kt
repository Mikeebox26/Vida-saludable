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
    @Synchronized fun check(install: Boolean, reopen: Boolean = false): String {
        status = "Buscando actualización…"
        val tag = com.vidasaludable.app.Releases.latestTag(REPO)
        val ver = tag.trimStart('v')
        Log.w("Actualización: instalada $current, última $tag")
        if (!com.vidasaludable.app.Releases.isNewer(tag, current)) return "Ya tienes la última versión ($current).".also { status = it }
        if (!install) return "Hay una versión nueva: $ver (tienes la $current).".also { status = it }
        status = "Bajando la versión $ver…"
        val name = "VidaSaludable-Windows-$ver.exe"
        val file = File(Config.dir, name)
        download(com.vidasaludable.app.Releases.downloadUrl(REPO, tag, name), file)
        if (file.length() < 5_000_000) { file.delete(); error("La descarga salió incompleta.") }
        Log.w("Instalando ${file.name} (${file.length() / 1_000_000} MB)")
        status = "Instalando $ver… la app se cerrará y volverá a abrirse sola."
        runInstaller(file, ver, reopen)
        return status
    }

    private val logFile get() = File(Config.dir, "instalacion.log")
    private val pending get() = File(Config.dir, "actualizando.txt")

    /**
     * El instalador corre aparte con un pequeño guion: espera a que esta app se cierre, instala en silencio
     * (cerrando la copia abierta), guarda un registro y vuelve a abrir la app. Así ningún archivo queda en uso.
     */
    private fun runInstaller(file: File, ver: String, reopen: Boolean) {
        val exe = Win.exePath() ?: "C:\\Program Files\\VidaSaludable\\VidaSaludable.exe"
        pending.writeText(ver)
        val script = File(Config.dir, "actualizar.cmd")
        script.writeText(listOf(
            "@echo off",
            "ping -n 4 127.0.0.1 >nul",
            "taskkill /F /IM VidaSaludable.exe >nul 2>&1",
            "\"${file.absolutePath}\" /VERYSILENT /SUPPRESSMSGBOXES /NORESTART /SP- /CLOSEAPPLICATIONS /FORCECLOSEAPPLICATIONS /LOG=\"${logFile.absolutePath}\"",
            "ping -n 3 127.0.0.1 >nul",
            if (reopen) "start \"\" \"$exe\"" else "start \"\" \"$exe\" --fondo",
        ).joinToString("\r\n") + "\r\n")
        Config.saveUsage()
        ProcessBuilder("cmd", "/c", "start", "\"\"", "/min", "cmd", "/c", script.absolutePath).start()
        Thread.sleep(800)
        kotlin.system.exitProcess(0)
    }

    /** Al abrir: si había una actualización en curso y no quedó, se avisa con lo que dijo el instalador. */
    fun reportPending(parent: java.awt.Component?, show: Boolean) {
        val want = try { pending.takeIf { it.exists() }?.readText()?.trim() } catch (_: Exception) { null } ?: return
        if (!com.vidasaludable.app.Releases.isNewer(want, current)) { pending.delete(); Log.w("Actualización a $want instalada"); return }
        if (!show) return
        pending.delete()
        val tail = try { logFile.readLines().takeLast(6).joinToString("\n") } catch (_: Exception) { "" }
        Log.w("La actualización a $want no quedó instalada. $tail")
        javax.swing.SwingUtilities.invokeLater {
            javax.swing.JOptionPane.showMessageDialog(parent,
                "La actualización a la versión $want no se pudo instalar sola (sigues en la $current).\n" +
                    "Bájala e instálala a mano desde:\nhttps://github.com/$REPO/releases/latest",
                "Actualizaciones", javax.swing.JOptionPane.WARNING_MESSAGE)
        }
    }

    /**
     * El botón "Buscar actualizaciones": revisa, y si hay una versión nueva pregunta y la instala aquí mismo
     * (sin abrir el navegador ni descargar nada a mano).
     */
    fun checkFromButton(parent: java.awt.Component?) {
        Thread {
            val found = try { check(install = false) } catch (e: Exception) { Log.w("revisar: ${e.message}"); "No se pudo revisar: ${e.message}" }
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
                    val msg = try { check(install = true, reopen = true) } catch (e: Exception) { Log.w("actualizar: ${e.message}"); "No se pudo instalar: ${e.message}" }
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
