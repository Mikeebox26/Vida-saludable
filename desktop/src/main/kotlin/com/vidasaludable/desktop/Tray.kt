package com.vidasaludable.desktop

import java.awt.Color
import java.awt.MenuItem
import java.awt.PopupMenu
import java.awt.RenderingHints
import java.awt.SystemTray
import java.awt.TrayIcon
import java.awt.image.BufferedImage

/** Ícono junto al reloj de Windows: la app sigue cuidando aunque se cierre la ventana. */
object Tray {

    val icon: BufferedImage by lazy {
        val img = BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.color = Color(0x2E, 0x7D, 0x5B)
        g.fillOval(2, 2, 60, 60)
        g.color = Color.WHITE
        g.fillOval(18, 14, 28, 36)
        g.color = Color(0x2E, 0x7D, 0x5B)
        g.fillRect(30, 20, 4, 36)
        g.dispose()
        img
    }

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
