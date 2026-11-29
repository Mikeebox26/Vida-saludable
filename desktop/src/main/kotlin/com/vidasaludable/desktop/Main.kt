package com.vidasaludable.desktop

import java.io.PrintWriter
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import javax.swing.JOptionPane
import javax.swing.SwingUtilities
import javax.swing.UIManager
import kotlin.system.exitProcess

/**
 * Vida Saludable para Windows.
 * Argumentos: --fondo (abierta por la tarea programada, sin ventana) y --desinstalar (lo usa el desinstalador).
 */
private const val PORT = 47623

fun main(args: Array<String>) {
    try { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()) } catch (_: Exception) {}
    Theme.install()
    val background = "--fondo" in args

    if ("--desinstalar" in args) uninstall()

    // Una sola copia: si ya está abierta, se le pide que muestre su ventana.
    val lock = try {
        ServerSocket(PORT, 5, InetAddress.getLoopbackAddress())
    } catch (_: Exception) {
        if (!background) try {
            Socket(InetAddress.getLoopbackAddress(), PORT).use { PrintWriter(it.getOutputStream(), true).println("mostrar") }
        } catch (_: Exception) {}
        exitProcess(0)
    }

    if (!Win.isAdmin()) {
        lock.close()
        // La tarea programada no debe pedir permiso cada minuto.
        if (background) exitProcess(0)
        if (Win.relaunchAsAdmin(args)) exitProcess(0)
        JOptionPane.showMessageDialog(null,
            "Vida Saludable necesita permiso de administrador para proteger los navegadores y el DNS.\n" +
                "Ábrela otra vez y responde \"Sí\" cuando Windows lo pregunte.",
            "Vida Saludable", JOptionPane.WARNING_MESSAGE)
        exitProcess(1)
    }

    Log.w("Inicio ${if (background) "(fondo)" else ""}")
    val localDns = DnsServer.start()
    Thread({
        while (true) {
            try { if (Config.protectionOn) Protection.apply(DnsServer.running) } catch (e: Exception) { Log.w("protección: ${e.message}") }
            Thread.sleep(5 * 60_000)
        }
    }, "proteccion").apply { isDaemon = true; start() }
    Watcher.start()
    Agenda.start()
    Updater.start()
    // Con la sesión de Google iniciada, los ajustes se guardan solos cada hora.
    Thread({
        while (true) {
            Thread.sleep(60 * 60_000)
            if (Google.signedIn) try { Google.backup() } catch (e: Exception) { Log.w("respaldo: ${e.message}") }
        }
    }, "respaldo").apply { isDaemon = true; start() }
    Runtime.getRuntime().addShutdownHook(Thread { Config.saveUsage() })

    SwingUtilities.invokeLater {
        val w = MainWindow(localDns)
        if (!Config.hasPin) {
            w.isVisible = true
            while (!Config.hasPin) Pin.create(w)
        } else if (background && Config.launcherOnStart && ManagementUptime.justBooted()) {
            w.showHome()
        } else if (!background) {
            w.showWindow()
        }
        Tray.install { w.showWindow() }
        Thread({
            while (true) {
                try {
                    lock.accept().use { s ->
                        if (s.getInputStream().bufferedReader().readLine() == "mostrar") SwingUtilities.invokeLater { w.showWindow() }
                    }
                } catch (_: Exception) {}
            }
        }, "mostrar").apply { isDaemon = true; start() }
    }
}

/** Lo llama el desinstalador: pide el PIN, quita las reglas y cierra la copia abierta. Sale con 0 si se puede desinstalar. */
private fun uninstall(): Nothing {
    if (!Pin.ask(null, "PIN para desinstalar Vida Saludable")) exitProcess(1)
    val me = ProcessHandle.current().pid()
    ProcessHandle.allProcesses().filter { p ->
        p.pid() != me && p.info().command().map { it.lowercase().endsWith("vidasaludable.exe") }.orElse(false)
    }.forEach { it.destroyForcibly() }
    Protection.remove()
    exitProcess(0)
}

/** ¿Se acaba de encender o iniciar sesión? (para no abrir la pantalla de inicio cada vez que Windows reabre la app). */
private object ManagementUptime {
    fun justBooted(): Boolean {
        if (!Win.isWindows) return true
        // Minutos desde que el usuario inició sesión (proceso explorer más antiguo).
        val start = ProcessHandle.allProcesses()
            .filter { p -> p.info().command().map { it.lowercase().endsWith("\\explorer.exe") }.orElse(false) }
            .map { it.info().startInstant().orElse(null) }
            .filter { it != null }
            .min(Comparator.naturalOrder())
            .orElse(null) ?: return true
        return java.time.Duration.between(start, java.time.Instant.now()).toMinutes() < 5
    }
}
