package com.vidasaludable.desktop

import java.awt.MenuItem
import java.awt.PopupMenu
import java.awt.SystemTray
import java.awt.TrayIcon
import java.awt.image.BufferedImage

/** Ícono junto al reloj de Windows: la app sigue cuidando aunque se cierre la ventana. */
object Tray {

    /** Ícono de Vida Saludable (el brote con sol, ver AppIcons). */
    val icon: BufferedImage by lazy { AppIcons.image(AppIcons.App.VIDA, 64) }

    /** Varios tamaños para las ventanas (barra de tareas, Alt+Tab). */
    val images: List<BufferedImage> by lazy { AppIcons.windowImages(AppIcons.App.VIDA) }

    fun install(open: () -> Unit) {
        if (!SystemTray.isSupported()) return
        val menu = PopupMenu()
        menu.add(MenuItem("Abrir Vida Saludable").apply { addActionListener { open() } })
        menu.add(MenuItem("Buscar actualizaciones").apply { addActionListener { Updater.checkFromButton(null) } })
        val t = TrayIcon(icon, "Vida Saludable: protección encendida", menu).apply {
            isImageAutoSize = true
            addActionListener { open() }
        }
        try { SystemTray.getSystemTray().add(t) } catch (_: Exception) {}
    }
}
