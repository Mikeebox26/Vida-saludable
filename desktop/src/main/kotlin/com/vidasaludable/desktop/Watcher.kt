package com.vidasaludable.desktop

import com.vidasaludable.app.Blocklist
import com.vidasaludable.app.ExplicitText
import java.awt.Robot
import java.awt.event.KeyEvent

/**
 * Revisa cada segundo qué programa está al frente:
 * - suma el tiempo de uso de hoy (si el usuario está usando el computador),
 * - en el navegador, cierra la pestaña si el título es sexual (ExplicitText, el mismo del celular),
 * - al agotarse un límite, activa el modo investigación hasta medianoche,
 * - en modo investigación cierra los programas que no son de estudio y tapa la pantalla con la frase.
 */
object Watcher {

    val BROWSERS = setOf("chrome.exe", "brave.exe", "msedge.exe", "firefox.exe", "opera.exe", "opera_gx.exe", "vivaldi.exe")

    /** Partes de Windows: nunca se cuentan ni se cierran. */
    private val SYSTEM = setOf(
        "vidasaludable.exe", "java.exe", "javaw.exe", "explorer.exe", "searchhost.exe", "searchapp.exe",
        "startmenuexperiencehost.exe", "shellexperiencehost.exe", "applicationframehost.exe", "lockapp.exe",
        "textinputhost.exe", "taskmgr.exe", "systemsettings.exe", "consent.exe", "logonui.exe", "dwm.exe",
        "rundll32.exe", "mmc.exe", "control.exe", "ctfmon.exe", "sihost.exe", "credentialuibroker.exe",
        "openwith.exe", "pickerhost.exe", "screenclippinghost.exe", "snippingtool.exe", "",
    )

    /** En modo investigación también funcionan: estudio y llamadas (WhatsApp queda bloqueado, como en el celular). */
    private val STUDY = setOf(
        "notepad.exe", "calc.exe", "calculatorapp.exe", "winword.exe", "excel.exe", "powerpnt.exe", "onenote.exe",
        "acrord32.exe", "acrobat.exe", "sumatrapdf.exe", "wordpad.exe", "zoom.exe", "ms-teams.exe", "teams.exe",
        "skype.exe",
    )

    private val ALLOWED_PREFIXES = listOf("vidasaludable", "unins", "setup", "install")

    fun allowedDuringResearch(exe: String) =
        exe in SYSTEM || exe in BROWSERS || exe in STUDY || ALLOWED_PREFIXES.any { exe.startsWith(it) }

    fun isSystem(exe: String) = exe in SYSTEM || exe.startsWith("vidasaludable")

    /** Lo pone la ventana principal: abre YouTube sano. */
    @Volatile var onYoutubeHome: (() -> Unit)? = null
    private val YOUTUBE_HOME = Regex("^(\\(\\d+\\) )?YouTube$")

    private val robot by lazy { try { Robot() } catch (_: Throwable) { null } }
    private var lastTabClose = 0L
    private var lastKill = 0L

    fun start() {
        Thread({ loop() }, "vigilante").apply { isDaemon = true; start() }
    }

    /**
     * Cada 0,2 s revisa el título del navegador (para cerrar una búsqueda prohibida antes de que se vean los
     * resultados); el resto (tiempo de uso, límites, modo investigación) va una vez por segundo.
     */
    private fun loop() {
        var tick = 0
        while (true) {
            try {
                if (tick % 5 == 0) check() else quickBrowserCheck()
            } catch (e: Exception) {
                Log.w("vigilante: ${e.message}")
            }
            if (++tick % 150 == 0) Config.saveUsage()
            Thread.sleep(200)
        }
    }

    private fun quickBrowserCheck() {
        if (!Config.protectionOn) return
        val fg = Win.foreground() ?: return
        if (fg.exe !in BROWSERS || fg.title.isBlank()) return
        if (ExplicitText.isExplicit(fg.title.substringBeforeLast(" - "), Config.keywords))
            closeTab("Búsqueda bloqueada", "Esa búsqueda no está disponible en este computador. También se borra del historial.")
    }

    private fun check() {
        val fg = Win.foreground() ?: return
        val exe = fg.exe
        val active = Win.idleMs() < 2 * 60_000
        if (active && !isSystem(exe)) Config.addUsage(exe, 1)
        if (!Config.protectionOn) return

        // Títulos sexuales en el navegador: se cierra la pestaña.
        if (exe in BROWSERS && fg.title.isNotBlank()) {
            val page = fg.title.substringBeforeLast(" - ")
            when {
                Config.redirectYoutube && YOUTUBE_HOME.matches(page.trim()) && onYoutubeHome != null -> {
                    val now = System.currentTimeMillis()
                    if (now - lastTabClose > 2500) {
                        lastTabClose = now
                        pressCtrlW()
                        onYoutubeHome?.invoke()
                    }
                }
                ExplicitText.isExplicit(page, Config.keywords) ->
                    closeTab("Contenido bloqueado", "Esa página no está disponible en este computador. También se borra del historial.")
                Config.researchMode && Blocklist.ENTERTAINMENT_WORDS.any { page.lowercase().contains(it) } ->
                    closeTab("Modo investigación", "Hasta la medianoche el navegador es solo para investigar y estudiar.")
            }
        }

        // Límite diario agotado: modo investigación hasta medianoche.
        val limit = Config.limits[exe]
        if (!Config.researchMode && limit != null && (Config.usageToday()[exe] ?: 0L) >= limit * 60L) {
            Config.startResearch(exe)
            Config.saveUsage()
            Log.w("Límite agotado en $exe: modo investigación")
        }

        if (Config.researchMode && !allowedDuringResearch(exe)) {
            val now = System.currentTimeMillis()
            if (now - lastKill > 1500) {
                lastKill = now
                Win.kill(exe)
                Overlay.show(
                    "Modo investigación hasta la medianoche",
                    "Se cerró ${exe.removeSuffix(".exe")}. Solo funcionan el navegador (sin entretenimiento), estudio y llamadas.",
                )
            }
        }
    }

    private fun pressCtrlW() {
        robot?.run {
            keyPress(KeyEvent.VK_CONTROL); keyPress(KeyEvent.VK_W)
            keyRelease(KeyEvent.VK_W); keyRelease(KeyEvent.VK_CONTROL)
        }
    }

    private fun closeTab(title: String, detail: String) {
        val now = System.currentTimeMillis()
        if (now - lastTabClose < 1200) return
        lastTabClose = now
        // Primero se cierra la pestaña (el navegador aún tiene el foco) y enseguida se tapa la pantalla.
        pressCtrlW()
        Overlay.show(title, detail, 4)
    }
}
