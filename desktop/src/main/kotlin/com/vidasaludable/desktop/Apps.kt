package com.vidasaludable.desktop

import java.io.File
import javax.swing.Icon
import javax.swing.filechooser.FileSystemView

/**
 * Programas del menú Inicio de Windows para la pantalla de inicio de la app: solo programas,
 * nada de archivos (notas, PDF, enlaces a páginas, desinstaladores ni ayudas).
 */
object Apps {

    class App(val name: String, val appId: String, val exe: String?, val shortcut: File?) {
        val icon: Icon? by lazy {
            shortcut?.let { runCatching { FileSystemView.getFileSystemView().getSystemIcon(it, 40, 40) }.getOrNull() }
        }
    }

    private val SKIP_WORDS = listOf(
        "uninstall", "desinstal", "unins", "help", "ayuda", "readme", "léeme", "leeme", "manual", "documentation",
        "documentación", "license", "licencia", "release notes", "notas de la versión", "website", "sitio web", "web site",
        "changelog", "what's new", "novedades", "support", "soporte", "faq", "tutorial", "guía", "guide", "debug",
    )
    private val FILE_EXT = listOf(
        ".txt", ".pdf", ".doc", ".docx", ".rtf", ".md", ".chm", ".htm", ".html", ".url", ".log", ".ini", ".xml", ".json",
        ".jpg", ".png", ".mp3", ".mp4", ".xls", ".xlsx", ".csv", ".zip",
    )
    // Visores de ayuda: no son programas para el usuario.
    private val SKIP_EXES = setOf("hh.exe", "winhlp32.exe")

    @Volatile var list: List<App> = emptyList()
        private set

    private fun startMenuDirs(): List<File> = listOfNotNull(
        System.getenv("ProgramData")?.let { File(it, "Microsoft\\Windows\\Start Menu\\Programs") },
        System.getenv("APPDATA")?.let { File(it, "Microsoft\\Windows\\Start Menu\\Programs") },
    )

    /** Lee los programas (tarda uno o dos segundos). */
    fun load(): List<App> {
        if (!Win.isWindows) return emptyList()
        // Accesos directos .lnk: dan el ícono y el programa al que apuntan.
        val shortcuts = startMenuDirs().flatMap { d -> d.walkTopDown().filter { it.isFile && it.name.endsWith(".lnk", true) }.toList() }
        val byName = shortcuts.groupBy { it.name.dropLast(4).lowercase() }.mapValues { it.value.first() }
        val script = """
            [Console]::OutputEncoding = [Text.Encoding]::UTF8
            ${'$'}sh = New-Object -ComObject WScript.Shell
            ${'$'}targets = @{}
            foreach (${'$'}d in @(${'$'}env:ProgramData + '\Microsoft\Windows\Start Menu\Programs', ${'$'}env:APPDATA + '\Microsoft\Windows\Start Menu\Programs')) {
              Get-ChildItem -Path ${'$'}d -Recurse -Filter *.lnk -ErrorAction SilentlyContinue | ForEach-Object {
                try { ${'$'}targets[${'$'}_.BaseName.ToLower()] = ${'$'}sh.CreateShortcut(${'$'}_.FullName).TargetPath } catch {}
              }
            }
            Get-StartApps | ForEach-Object { 'APP|' + ${'$'}_.Name + '|' + ${'$'}_.AppID + '|' + ${'$'}targets[${'$'}_.Name.ToLower()] }
        """.trimIndent()
        val out = Win.powershell(script, timeoutSec = 60).out
        val apps = out.lines().filter { it.startsWith("APP|") }.mapNotNull { line ->
            val parts = line.split('|')
            if (parts.size < 3) return@mapNotNull null
            val name = parts[1].trim()
            val id = parts[2].trim()
            val target = parts.getOrNull(3)?.trim().orEmpty()
            val exe = target.takeIf { it.endsWith(".exe", true) }?.let { File(it).name.lowercase() }
            val low = name.lowercase()
            val idLow = id.lowercase()
            when {
                name.isEmpty() || id.isEmpty() -> null
                SKIP_WORDS.any { low.contains(it) } -> null
                idLow.startsWith("http") || FILE_EXT.any { idLow.endsWith(it) } -> null
                target.isNotEmpty() && FILE_EXT.any { target.lowercase().endsWith(it) } -> null
                exe != null && (exe in SKIP_EXES || exe.startsWith("unins")) -> null
                else -> App(name, id, exe, byName[low])
            }
        }.distinctBy { it.name.lowercase() }.sortedBy { it.name.lowercase() }
        list = apps
        return apps
    }

    /** Accesos directos de programas del escritorio de Windows (sin archivos ni carpetas). */
    class Shortcut(val name: String, val file: File, val exe: String?) {
        val icon: Icon? by lazy { runCatching { FileSystemView.getFileSystemView().getSystemIcon(file, 48, 48) }.getOrNull() }
        val isYoutube get() = name.lowercase().contains("youtube")
    }

    @Volatile var desktop: List<Shortcut> = emptyList()
        private set

    fun loadDesktop(): List<Shortcut> {
        if (!Win.isWindows) return emptyList()
        val script = """
            [Console]::OutputEncoding = [Text.Encoding]::UTF8
            ${'$'}sh = New-Object -ComObject WScript.Shell
            foreach (${'$'}d in @([Environment]::GetFolderPath('Desktop'), [Environment]::GetFolderPath('CommonDesktopDirectory'))) {
              Get-ChildItem -Path ${'$'}d -Filter *.lnk -ErrorAction SilentlyContinue | ForEach-Object {
                ${'$'}t = ''
                try { ${'$'}t = ${'$'}sh.CreateShortcut(${'$'}_.FullName).TargetPath } catch {}
                'LNK|' + ${'$'}_.BaseName + '|' + ${'$'}_.FullName + '|' + ${'$'}t
              }
            }
        """.trimIndent()
        val list = Win.powershell(script, timeoutSec = 40).out.lines().filter { it.startsWith("LNK|") }.mapNotNull { line ->
            val p = line.split('|')
            if (p.size < 3) return@mapNotNull null
            val name = p[1].trim(); val path = p[2].trim(); val target = p.getOrNull(3)?.trim().orEmpty()
            val low = name.lowercase(); val t = target.lowercase()
            when {
                name.isEmpty() || name.equals("Vida Saludable", true) -> null
                SKIP_WORDS.any { low.contains(it) } -> null
                // Solo programas: el destino es un .exe o una app de la Tienda (sin destino). Nada de archivos ni carpetas.
                target.isNotEmpty() && !t.endsWith(".exe") -> null
                t.endsWith(".exe") && File(t).name.let { it in SKIP_EXES || it.startsWith("unins") } -> null
                else -> Shortcut(name, File(path), if (t.endsWith(".exe")) File(t).name else null)
            }
        }.distinctBy { it.name.lowercase() }
        desktop = list
        return list
    }

    /** Abre un acceso directo como usuario normal (no como administrador). */
    fun open(s: Shortcut) {
        try { ProcessBuilder("explorer.exe", s.file.absolutePath).start() } catch (e: Exception) { Log.w("No se pudo abrir ${s.name}: ${e.message}") }
    }

    fun blocked(s: Shortcut): Boolean {
        if (!Config.researchMode || !Config.protectionOn) return false
        val exe = s.exe ?: return false
        return !Watcher.allowedDuringResearch(exe)
    }

    /** ¿Está bloqueado ahora (modo investigación)? */
    fun blocked(app: App): Boolean {
        if (!Config.researchMode || !Config.protectionOn) return false
        val exe = app.exe ?: return false
        return !Watcher.allowedDuringResearch(exe)
    }

    /** Abre el programa como lo haría el menú Inicio (sin permisos de administrador). */
    fun open(app: App) {
        try {
            ProcessBuilder("explorer.exe", "shell:AppsFolder\\" + app.appId).start()
        } catch (e: Exception) {
            Log.w("No se pudo abrir ${app.name}: ${e.message}")
        }
    }

    // ---------- Escritorio de Windows sin archivos ----------

    private const val ADVANCED = "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Explorer\\Advanced"

    /** Oculta (o muestra) los íconos y archivos del escritorio de Windows. */
    fun hideDesktopFiles(hide: Boolean) {
        if (!Win.isWindows) return
        Win.run("reg", "add", ADVANCED, "/v", "HideIcons", "/t", "REG_DWORD", "/d", if (hide) "1" else "0", "/f", timeoutSec = 10)
        // Reinicia el Explorador para que se note al momento.
        Win.powershell("Stop-Process -Name explorer -Force; Start-Sleep -Seconds 2; if (-not (Get-Process explorer -ErrorAction SilentlyContinue)) { Start-Process explorer }")
    }
}
