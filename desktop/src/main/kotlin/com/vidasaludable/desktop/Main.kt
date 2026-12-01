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

    // Conector para Claude de escritorio: habla por stdio y no abre ventanas.
    if ("--mcp" in args || System.getProperty("jpackage.app-path")?.lowercase()?.endsWith("vidasaludable-claude.exe") == true) {
        McpServer.run(); exitProcess(0)
    }

    if ("--desinstalar" in args) uninstall()
    com.vidasaludable.app.Blocklist.userSites = Config.blockedSites.toSet()

    // Una sola copia: si ya está abierta, se le pide que muestre su ventana.
    val lock = try {
        ServerSocket(PORT, 5, InetAddress.getLoopbackAddress())
    } catch (_: Exception) {
        if (!background) try {
            Socket(InetAddress.getLoopbackAddress(), PORT).use {
                PrintWriter(it.getOutputStream(), true).println(if ("--crece" in args) "crece" else "mostrar")
            }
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
    History.start()
    Agenda.start()
    Updater.start()
    Updater.reportPending(null, show = !background)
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
        val desk = DesktopWindow { w.showWindow() }
        w.desktop = desk
        UiHooks.openSettings = { SwingUtilities.invokeLater { w.showWindow() } }
        UiHooks.showDesktop = { SwingUtilities.invokeLater { desk.showDesktop() } }
        UiHooks.openSection = { key -> SwingUtilities.invokeLater { w.showWindow(); w.openSection(key) } }
        // Lo primero: iniciar sesión (correo y contraseña, o Google).
        if (!background && Welcome.needed) Welcome.show(null)
        if (!Config.hasPin) {
            w.isVisible = true
            while (!Config.hasPin) Pin.create(w)
        }
        // El escritorio propio sale al encender (y si la app se reabre, vuelve a ponerse).
        if (Config.launcherOnStart) desk.showDesktop()
        if ("--crece" in args) CreceWindow.open()
        else if (!background && Config.hasPin) w.showWindow()
        Tray.install { w.showWindow() }
        if (Config.showOrb) AiOrb.show()
        Thread({
            while (true) {
                try {
                    lock.accept().use { s ->
                        val line = s.getInputStream().bufferedReader(Charsets.UTF_8).readLine() ?: ""
                        when {
                            line == "mostrar" -> SwingUtilities.invokeLater { w.showWindow() }
                            line == "crece" -> CreceWindow.open()
                            line.startsWith("tool ") -> {
                                s.getOutputStream().write((McpServer.handle(line) + "\n").toByteArray(Charsets.UTF_8))
                                s.getOutputStream().flush()
                            }
                        }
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
