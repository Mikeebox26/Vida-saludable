package com.vidasaludable.desktop

import com.sun.jna.Native
import com.sun.jna.platform.win32.Kernel32
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinUser
import com.sun.jna.ptr.IntByReference
import java.io.File
import java.util.concurrent.TimeUnit

/** Lo propio de Windows: comandos del sistema, permisos de administrador y la ventana que está al frente. */
object Win {

    val isWindows = System.getProperty("os.name").lowercase().startsWith("windows")

    class Result(val code: Int, val out: String)

    /** Ejecuta un comando sin ventana y espera a que termine. */
    fun run(vararg cmd: String, env: Map<String, String> = emptyMap(), timeoutSec: Long = 60): Result = try {
        val pb = ProcessBuilder(*cmd).redirectErrorStream(true)
        pb.environment().putAll(env)
        val p = pb.start()
        val out = StringBuilder()
        val reader = Thread { p.inputStream.bufferedReader().forEachLine { out.appendLine(it) } }.apply { isDaemon = true; start() }
        if (!p.waitFor(timeoutSec, TimeUnit.SECONDS)) { p.destroyForcibly(); Result(-1, "tiempo agotado") }
        else { reader.join(2000); Result(p.exitValue(), out.toString()) }
    } catch (e: Exception) {
        Result(-1, e.message ?: "error")
    }

    fun powershell(script: String, env: Map<String, String> = emptyMap(), timeoutSec: Long = 60) =
        run("powershell.exe", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-Command", script,
            env = env, timeoutSec = timeoutSec)

    /** ¿Corre como administrador? (sin eso no se pueden poner las reglas de los navegadores ni el DNS). */
    fun isAdmin(): Boolean = !isWindows || run("net", "session", timeoutSec = 15).code == 0

    /** Ruta del VidaSaludable.exe instalado (la pone el empaquetador). */
    fun exePath(): String? = System.getProperty("jpackage.app-path")?.takeIf { File(it).exists() }

    /** Cierra y vuelve a abrir la app (para aplicar el tema de colores). Ya corre como administrador. */
    fun restartApp() {
        val exe = exePath()
        if (exe != null) try {
            ProcessBuilder("cmd", "/c", "timeout /t 2 /nobreak >nul & start \"\" \"$exe\"").start()
        } catch (e: Exception) { Log.w("reabrir: ${e.message}") }
        Config.saveUsage()
        kotlin.system.exitProcess(0)
    }

    /** Se vuelve a abrir pidiendo permiso de administrador (el "¿Desea permitir...?" de Windows). */
    fun relaunchAsAdmin(args: Array<String>): Boolean {
        val exe = exePath() ?: return false
        val argList = if (args.isEmpty()) "" else " -ArgumentList '" + args.joinToString(" ") { it.replace("'", "") } + "'"
        return powershell("Start-Process -FilePath '${exe.replace("'", "''")}'$argList -Verb RunAs").code == 0
    }

    // ---------- Ventana al frente ----------

    class Foreground(val pid: Int, val exe: String, val title: String)

    fun foreground(): Foreground? {
        if (!isWindows) return null
        return try {
            val u = User32.INSTANCE
            val hwnd = u.GetForegroundWindow() ?: return null
            val pidRef = IntByReference()
            u.GetWindowThreadProcessId(hwnd, pidRef)
            val len = u.GetWindowTextLength(hwnd)
            val buf = CharArray(len + 1)
            u.GetWindowText(hwnd, buf, buf.size)
            val title = Native.toString(buf)
            Foreground(pidRef.value, exeOf(pidRef.value.toLong()) ?: "", title)
        } catch (_: Throwable) {
            null
        }
    }

    fun exeOf(pid: Long): String? =
        ProcessHandle.of(pid).flatMap { it.info().command() }.map { File(it).name.lowercase() }.orElse(null)

    /** Milisegundos desde que se tocó el teclado o el ratón por última vez. */
    fun idleMs(): Long {
        if (!isWindows) return 0
        return try {
            val info = WinUser.LASTINPUTINFO()
            User32.INSTANCE.GetLastInputInfo(info)
            (Kernel32.INSTANCE.GetTickCount() - info.dwTime).toLong() and 0xFFFFFFFFL
        } catch (_: Throwable) {
            0
        }
    }

    /** Abre una página en el navegador del usuario (sin permisos de administrador). */
    fun openUrl(url: String) {
        try {
            if (!isWindows) { java.awt.Desktop.getDesktop().browse(java.net.URI(url)); return }
            // explorer.exe con una URL larga (la de Google lleva muchos parámetros y "&") abre el Explorador de
            // archivos en vez del navegador. Se guarda la dirección en un acceso directo .url y explorer.exe lo
            // abre: así sale el navegador predeterminado y sin permisos de administrador.
            // Va en C:\ProgramData\VidaSaludable (no en la carpeta temporal del administrador) para que la sesión
            // normal del usuario lo pueda leer.
            val link = File(Config.dir, "abrir.url")
            link.writeText("[InternetShortcut]\r\nURL=$url\r\n")
            ProcessBuilder("explorer.exe", link.absolutePath).start()
        } catch (e: Exception) {
            Log.w("No se pudo abrir $url: ${e.message}")
        }
    }

    /** Cierra el programa y todas sus ventanas (como "Finalizar tarea"). */
    fun kill(exe: String) {
        if (exe.isBlank()) return
        run("taskkill", "/F", "/T", "/IM", exe, timeoutSec = 15)
    }
}
