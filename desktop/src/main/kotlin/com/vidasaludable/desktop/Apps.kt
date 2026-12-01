package com.vidasaludable.desktop

import java.awt.Image
import java.io.File
import javax.imageio.ImageIO
import javax.swing.Icon
import javax.swing.ImageIcon
import javax.swing.filechooser.FileSystemView

/**
 * Programas instalados para el escritorio Vida Saludable: solo programas de verdad (Claude, Word, AutoCAD,
 * navegadores, WhatsApp…), nada de archivos ni herramientas de Windows (registro, servicios, lupa, etc.).
 * Cada uno con su ícono original, sacado del programa en alta resolución.
 */
object Apps {

    class App(val name: String, val appId: String, val exe: String?, val shortcut: File?,
              val target: String = "", val logo: String = "", val png: String = "") {
        val icon: Icon? by lazy { iconFor(target, shortcut, logo, png) }
    }

    /** El ícono real: el PNG sacado del programa, el logo de la app de la Tienda o, si no, el de Windows. */
    fun iconFor(target: String?, shortcut: File?, logo: String?, png: String? = null, size: Int = 48): Icon? {
        for (f in listOf(png, logo)) if (!f.isNullOrBlank()) runCatching {
            val img = ImageIO.read(File(f))
            if (img != null) return ImageIcon(img.getScaledInstance(size, size, Image.SCALE_SMOOTH))
        }
        val fsv = FileSystemView.getFileSystemView()
        if (!target.isNullOrBlank() && target.endsWith(".exe", true)) {
            val f = File(target)
            if (f.isFile) runCatching { fsv.getSystemIcon(f, size, size) }.getOrNull()?.let { return it }
        }
        if (shortcut != null) runCatching { fsv.getSystemIcon(shortcut, size, size) }.getOrNull()?.let { return it }
        return null
    }

    /** Carpetas del menú Inicio que son herramientas de Windows, no programas. */
    private val SKIP_FOLDERS = listOf(
        "windows tools", "herramientas de windows", "administrative tools", "herramientas administrativas",
        "accessibility", "accesibilidad", "system tools", "herramientas del sistema", "windows powershell",
        "maintenance", "mantenimiento", "windows accessories", "accesorios de windows", "accessories", "accesorios",
        "startup", "windows system", "sistema de windows", "windows administrative tools",
    )

    /** Nombres de funciones o ayudantes, no programas. */
    private val SKIP_WORDS = listOf(
        "uninstall", "desinstalar", "unins000", "help", "ayuda", "readme", "léeme", "leeme", "manual", "documentation",
        "documentación", "license", "licencia", "release notes", "notas de la versión", "website", "sitio web", "web site",
        "changelog", "what's new", "novedades", "support", "soporte", "faq", "tutorial", "guía", "guide", "debug",
        "report", "reportar", "crash", "crashreport", "reset", "online update", "update", "actualizar", "actualización", "image cache", "import", "export",
        "migrate", "attach", "3gb", "ole object", "configurar", "configuración", "configure", "configuration", "diagnóstico", "diagnostics", "repair", "reparar", "cleanup",
        "registry", "registro", "command prompt", "símbolo del sistema", "powershell", "terminal", "control panel",
        "panel de control", "services", "servicios", "event viewer", "visor de eventos", "task scheduler",
        "programador de tareas", "recovery", "recuperación", "odbc", "orígenes de datos", "iscsi", "defrag", "desfragmentar",
        "steps recorder", "print management", "magnifier", "lupa", "narrator", "narrador", "on-screen keyboard",
        "teclado en pantalla", "character map", "mapa de caracteres", "speech", "acceso por voz", "voice access",
        "live captions", "subtítulos en directo", "quick assist", "asistencia rápida", "remote desktop",
        "conexión a escritorio", "system information", "información del sistema", "resource monitor", "monitor de",
        "performance", "rendimiento", "disk cleanup", "liberador", "memory diagnostic", "computer management",
        "administración de equipos", "administrador de tareas", "task manager", "seguridad de", "windows security",
        "windows defender", "firewall", "audio center", "sound recorder", "grabadora", "recortes", "snipping",
        "feedback", "opiniones", "get started", "introducción", "tips", "sugerencias", "clock", "reloj", "alarms", "alarmas",
        "camera", "cámara", "sticky notes", "notas rápidas", "game bar", "copias de seguridad", "backup", "click to do",
        "dev home", "media player", "reproductor multimedia", "windows media", "photos", "fotos",
        "calculadora", "calculator", "bloc de notas", "notepad", "wordpad", "explorador de archivos", "file explorer",
        "microsoft store", "enlace móvil", "phone link", "directiva", "policy", "settings",
        "ejecutar", "xbox", "editor del registro", "cmd", "explorer",
    )
    private val FILE_EXT = listOf(
        ".txt", ".pdf", ".doc", ".docx", ".rtf", ".md", ".chm", ".htm", ".html", ".url", ".log", ".ini", ".xml", ".json",
        ".jpg", ".png", ".mp3", ".mp4", ".xls", ".xlsx", ".csv", ".zip", ".msc", ".cpl", ".bat", ".cmd", ".ps1", ".vbs",
    )
    private val SKIP_EXES = setOf("hh.exe", "winhlp32.exe", "mmc.exe", "cmd.exe", "powershell.exe", "rundll32.exe", "control.exe")

    /** Apps de la Tienda que vienen con Windows (funciones del sistema, no programas). */
    private val SYSTEM_APP_IDS = listOf(
        "microsoft.windows", "windows.", "microsoftwindows.", "microsoftcorporationii.", "microsoft.screensketch",
        "microsoft.paint", "microsoft.mspaint", "microsoft.microsoftstickynotes", "microsoft.getstarted", "microsoft.gethelp",
        "microsoft.yourphone", "microsoft.xbox", "microsoft.gamingapp", "microsoft.bing", "microsoft.people",
        "microsoft.zune", "microsoft.devhome", "microsoft.549981c3f5f10", "microsoft.powerautomatedesktop",
        "microsoft.secHealthui".lowercase(), "microsoft.microsoftsolitairecollection", "microsoft.mixedreality",
        "microsoft.microsoft3dviewer", "microsoft.windowsstore", "microsoft.storepurchaseapp", "microsoft.windowsterminal",
        "microsoft.applicationcompatibilityenhancements", "microsoft.autogenerated.", "microsoft.windowsfeedbackhub",
        // Carpetas de Windows y de System32 escritas como GUID.
        "{1ac14e77-02e7-4e5d-b744-2eb1ae5198b7}", "{f38bf404-1d43-42f2-9305-67de0b28fc23}", "{d65231b0-b2f1-4857-a4ce-a8e7c6ea7d27}",
    )

    @Volatile var list: List<App> = emptyList()
        private set

    private fun startMenuDirs(): List<File> = listOfNotNull(
        System.getenv("ProgramData")?.let { File(it, "Microsoft\\Windows\\Start Menu\\Programs") },
        System.getenv("APPDATA")?.let { File(it, "Microsoft\\Windows\\Start Menu\\Programs") },
    )

    /** Firma de los accesos instalados: cambia cuando se instala o desinstala un programa. */
    fun signature(): Long {
        if (!Win.isWindows) return 0
        val dirs = startMenuDirs() + listOfNotNull(System.getenv("USERPROFILE")?.let { File(it, "Desktop") },
            System.getenv("PUBLIC")?.let { File(it, "Desktop") })
        var sig = 0L
        for (d in dirs) d.walkTopDown().filter { it.isFile && it.name.endsWith(".lnk", true) }.forEach {
            sig = sig * 31 + it.absolutePath.hashCode() + it.lastModified()
        }
        return sig
    }

    /** Carpeta de íconos guardados. Al cambiar la forma de sacarlos (versión), se vuelven a sacar todos. */
    private val iconDir: File by lazy {
        val dir = File(Config.dir, "iconos")
        val mark = File(dir, "version-3")
        if (!mark.exists()) { dir.deleteRecursively(); dir.mkdirs(); runCatching { mark.writeText("3") } }
        dir.apply { mkdirs() }
    }

    /**
     * PowerShell: saca el ícono original de 64 px de cada acceso (el ícono que eligió el programa, o el del .exe)
     * y lo guarda como PNG. Así WhatsApp o Instagram instalados con Edge muestran su propio ícono, no el de Edge.
     */
    private val ICON_FN get() = """
        Add-Type -ReferencedAssemblies System.Drawing -TypeDefinition @'
        using System; using System.Drawing; using System.Drawing.Imaging; using System.Runtime.InteropServices;
        [ComImport, Guid("bcc18b79-ba16-442f-80c4-8a59c30c463b"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
        public interface IVsImageFactory { [PreserveSig] int GetImage(VsSize size, int flags, out IntPtr phbm); }
        [StructLayout(LayoutKind.Sequential)] public struct VsSize { public int cx; public int cy; }
        public static class VsIco {
          [DllImport("shell32.dll", CharSet = CharSet.Unicode, PreserveSig = false)]
          static extern void SHCreateItemFromParsingName(string path, IntPtr pbc, [MarshalAs(UnmanagedType.LPStruct)] Guid riid,
            [MarshalAs(UnmanagedType.Interface)] out IVsImageFactory ppv);
          [DllImport("gdi32.dll")] static extern bool DeleteObject(IntPtr h);
          // El mismo ícono que muestra el Explorador (escritorio y menú Inicio), con transparencia.
          public static bool Shell(string parsing, string png) {
            return ShellFlags(parsing, png, 0x1 | 0x4) || ShellFlags(parsing, png, 0x1) || ShellFlags(parsing, png, 0x0);
          }
          static bool ShellFlags(string parsing, string png, int flags) {
            IntPtr h = IntPtr.Zero;
            try {
              IVsImageFactory f;
              SHCreateItemFromParsingName(parsing, IntPtr.Zero, new Guid("bcc18b79-ba16-442f-80c4-8a59c30c463b"), out f);
              var sz = new VsSize(); sz.cx = 96; sz.cy = 96;
              if (f.GetImage(sz, flags, out h) != 0 || h == IntPtr.Zero) return false;
              using (var bmp = Image.FromHbitmap(h)) {
                // Sin canal de transparencia (24 bits): se guarda tal cual.
                if (bmp.PixelFormat != PixelFormat.Format32bppRgb && bmp.PixelFormat != PixelFormat.Format32bppArgb) { bmp.Save(png, ImageFormat.Png); return true; }
                var r = new Rectangle(0, 0, bmp.Width, bmp.Height);
                var d = bmp.LockBits(r, ImageLockMode.ReadOnly, bmp.PixelFormat);
                try {
                  using (var argb = new Bitmap(d.Width, d.Height, d.Stride, PixelFormat.Format32bppArgb, d.Scan0))
                  using (var copy = new Bitmap(argb)) {
                    bool any = false;
                    for (int y = 0; y < copy.Height && !any; y += 4) for (int x = 0; x < copy.Width; x += 4) if (copy.GetPixel(x, y).A != 0) { any = true; break; }
                    if (!any) return false;
                    copy.Save(png, ImageFormat.Png);
                  }
                } finally { bmp.UnlockBits(d); }
              }
              return true;
            } catch { return false; } finally { if (h != IntPtr.Zero) DeleteObject(h); }
          }
          [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Unicode)]
          public struct SFI { public IntPtr hIcon; public int iIcon; public uint attr;
            [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 260)] public string name;
            [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 80)] public string type; }
          [DllImport("shell32.dll", CharSet = CharSet.Unicode)] static extern IntPtr SHGetFileInfo(string p, uint a, ref SFI i, uint s, uint f);
          [DllImport("shell32.dll", EntryPoint = "SHGetFileInfoW")] static extern IntPtr SHGetFileInfoPidl(IntPtr p, uint a, ref SFI i, uint s, uint f);
          [DllImport("shell32.dll", CharSet = CharSet.Unicode)] static extern int SHParseDisplayName(string n, IntPtr bc, out IntPtr pidl, uint sfg, out uint sfo);
          [DllImport("ole32.dll")] static extern void CoTaskMemFree(IntPtr p);
          // Último recurso: el ícono que da Windows para ese archivo o acceso (como en el Explorador).
          public static bool Info(string parsing, string png) {
            try {
              var i = new SFI(); IntPtr pidl = IntPtr.Zero; uint o;
              const uint ICON = 0x100, PIDL = 0x8;
              if (parsing.StartsWith("shell:", StringComparison.OrdinalIgnoreCase)) {
                if (SHParseDisplayName(parsing, IntPtr.Zero, out pidl, 0, out o) != 0 || pidl == IntPtr.Zero) return false;
                SHGetFileInfoPidl(pidl, 0, ref i, (uint)Marshal.SizeOf(i), ICON | PIDL);
                CoTaskMemFree(pidl);
              } else SHGetFileInfo(parsing, 0, ref i, (uint)Marshal.SizeOf(i), ICON);
              if (i.hIcon == IntPtr.Zero) return false;
              using (var ic = Icon.FromHandle(i.hIcon)) using (var b = ic.ToBitmap()) b.Save(png, ImageFormat.Png);
              DestroyIcon(i.hIcon); return true;
            } catch { return false; }
          }
          [DllImport("user32.dll", CharSet = CharSet.Unicode)]
          static extern uint PrivateExtractIcons(string f, int i, int cx, int cy, IntPtr[] h, int[] id, uint n, uint flags);
          [DllImport("user32.dll")] static extern bool DestroyIcon(IntPtr h);
          public static bool Save(string file, int index, string png) {
            try {
              var h = new IntPtr[1]; var id = new int[1];
              uint n = PrivateExtractIcons(file, index, 64, 64, h, id, 1, 0);
              if (n == 0 || n == 0xFFFFFFFF || h[0] == IntPtr.Zero) return false;
              using (var ic = Icon.FromHandle(h[0])) using (var b = ic.ToBitmap()) b.Save(png, System.Drawing.Imaging.ImageFormat.Png);
              DestroyIcon(h[0]); return true;
            } catch { return false; }
          }
        }
        '@ -ErrorAction SilentlyContinue
        ${'$'}icoDir = '${iconDir.absolutePath.replace("'", "''")}'
        function ShellPng(${'$'}parsing) {
          if (-not ${'$'}parsing) { return '' }
          ${'$'}key = 'sh' + [BitConverter]::ToString([Security.Cryptography.MD5]::Create().ComputeHash([Text.Encoding]::UTF8.GetBytes(${'$'}parsing))).Replace('-', '')
          ${'$'}png = Join-Path ${'$'}icoDir (${'$'}key + '.png')
          if (Test-Path -LiteralPath ${'$'}png) { return ${'$'}png }
          if ([VsIco]::Shell(${'$'}parsing, ${'$'}png)) { return ${'$'}png }
          return ''
        }
        function InfoPng(${'$'}parsing) {
          if (-not ${'$'}parsing) { return '' }
          ${'$'}key = 'in' + [BitConverter]::ToString([Security.Cryptography.MD5]::Create().ComputeHash([Text.Encoding]::UTF8.GetBytes(${'$'}parsing))).Replace('-', '')
          ${'$'}png = Join-Path ${'$'}icoDir (${'$'}key + '.png')
          if (Test-Path -LiteralPath ${'$'}png) { return ${'$'}png }
          if ([VsIco]::Info(${'$'}parsing, ${'$'}png)) { return ${'$'}png }
          return ''
        }
        function IconPng(${'$'}lnk, ${'$'}target, ${'$'}iconLoc) {
          ${'$'}file = ''; ${'$'}idx = 0
          if (${'$'}iconLoc -and ${'$'}iconLoc -notmatch '^,') {
            ${'$'}parts = ${'$'}iconLoc.Split(','); ${'$'}file = [Environment]::ExpandEnvironmentVariables(${'$'}parts[0])
            if (${'$'}parts.Length -gt 1) { ${'$'}idx = [int]${'$'}parts[1] }
          }
          if (-not ${'$'}file -or -not (Test-Path -LiteralPath ${'$'}file)) { ${'$'}file = ${'$'}target; ${'$'}idx = 0 }
          if (-not ${'$'}file -or -not (Test-Path -LiteralPath ${'$'}file)) { ${'$'}file = ${'$'}lnk; ${'$'}idx = 0 }
          if (-not ${'$'}file) { return '' }
          ${'$'}key = [BitConverter]::ToString([Security.Cryptography.MD5]::Create().ComputeHash([Text.Encoding]::UTF8.GetBytes(${'$'}file + '|' + ${'$'}idx))).Replace('-', '')
          ${'$'}png = Join-Path ${'$'}icoDir (${'$'}key + '.png')
          if (Test-Path -LiteralPath ${'$'}png) { return ${'$'}png }
          if ([VsIco]::Save(${'$'}file, ${'$'}idx, ${'$'}png)) { return ${'$'}png }
          try {
            ${'$'}i = [System.Drawing.Icon]::ExtractAssociatedIcon(${'$'}file)
            if (${'$'}i) { ${'$'}i.ToBitmap().Save(${'$'}png, [System.Drawing.Imaging.ImageFormat]::Png); return ${'$'}png }
          } catch {}
          return ''
        }
    """.trimIndent()

    /** PowerShell que da el logo PNG de una app de la Tienda a partir de su AppID (Familia!App). */
    private val LOGO_FN = """
        ${'$'}pk = @{}
        try { Get-AppxPackage -ErrorAction SilentlyContinue | ForEach-Object { ${'$'}pk[${'$'}_.PackageFamilyName] = ${'$'}_.InstallLocation } } catch {}
        function Logo(${'$'}id) {
          if (${'$'}id -notmatch '!') { return '' }
          ${'$'}fam, ${'$'}appName = ${'$'}id.Split('!', 2)
          ${'$'}loc = ${'$'}pk[${'$'}fam]
          if (-not ${'$'}loc) { return '' }
          try {
            [xml]${'$'}m = Get-Content -LiteralPath (Join-Path ${'$'}loc 'AppxManifest.xml') -ErrorAction Stop
            ${'$'}app = @(${'$'}m.Package.Applications.Application) | Where-Object { ${'$'}_.Id -eq ${'$'}appName } | Select-Object -First 1
            if (-not ${'$'}app) { ${'$'}app = @(${'$'}m.Package.Applications.Application)[0] }
            ${'$'}ve = ${'$'}app.VisualElements
            ${'$'}l = ${'$'}ve.Square150x150Logo
            if (-not ${'$'}l) { ${'$'}l = ${'$'}ve.Square44x44Logo }
            if (-not ${'$'}l) { return '' }
            ${'$'}p = Join-Path ${'$'}loc ${'$'}l
            ${'$'}base = [IO.Path]::GetFileNameWithoutExtension(${'$'}p)
            ${'$'}f = Get-ChildItem -LiteralPath (Split-Path ${'$'}p) -Filter (${'$'}base + '*.png') -ErrorAction SilentlyContinue |
              Where-Object { ${'$'}_.Name -notmatch 'contrast|lightunplated|light\.png' } | Sort-Object Length -Descending | Select-Object -First 1
            if (${'$'}f) { return ${'$'}f.FullName } else { return '' }
          } catch { return '' }
        }
    """.trimIndent()

    /** ¿Es un programa de verdad? (no archivo, no herramienta de Windows, no ayudante). */
    private fun isProgram(name: String, id: String, target: String, folder: String): Boolean {
        val low = name.lowercase()
        val idLow = id.lowercase()
        val t = target.lowercase()
        val windir = (System.getenv("WINDIR") ?: "C:\\Windows").lowercase()
        val exe = t.takeIf { it.endsWith(".exe") }?.let { File(it).name }
        return when {
            name.isBlank() -> false
            SKIP_WORDS.any { w -> Regex("(^|[^\\p{L}\\d])" + Regex.escape(w) + "($|[^\\p{L}\\d])").containsMatchIn(low) } -> false
            SKIP_FOLDERS.any { folder.lowercase().split('\\').contains(it) } -> false
            idLow.startsWith("http") || FILE_EXT.any { idLow.endsWith(it) } -> false
            target.isNotEmpty() && !t.endsWith(".exe") -> false
            t.startsWith("$windir\\") -> false
            exe != null && (exe in SKIP_EXES || exe.startsWith("unins")) -> false
            target.isEmpty() && SYSTEM_APP_IDS.any { idLow.startsWith(it) } -> false
            else -> true
        }
    }

    /** Lee los programas (tarda unos segundos la primera vez, mientras guarda los íconos). */
    fun load(): List<App> {
        if (!Win.isWindows) return emptyList()
        val script = """
            [Console]::OutputEncoding = [Text.Encoding]::UTF8
            ${'$'}sh = New-Object -ComObject WScript.Shell
            $ICON_FN
            $LOGO_FN
            ${'$'}info = @{}
            foreach (${'$'}d in @(${'$'}env:ProgramData + '\Microsoft\Windows\Start Menu\Programs', ${'$'}env:APPDATA + '\Microsoft\Windows\Start Menu\Programs')) {
              Get-ChildItem -Path ${'$'}d -Recurse -Filter *.lnk -ErrorAction SilentlyContinue | ForEach-Object {
                try {
                  ${'$'}sc = ${'$'}sh.CreateShortcut(${'$'}_.FullName)
                  ${'$'}folder = ${'$'}_.DirectoryName.Substring([Math]::Min(${'$'}d.Length, ${'$'}_.DirectoryName.Length)).Trim('\')
                  ${'$'}info[${'$'}_.BaseName.ToLower()] = @(${'$'}_.FullName, ${'$'}sc.TargetPath, ${'$'}sc.IconLocation, ${'$'}folder)
                } catch {}
              }
            }
            Get-StartApps | ForEach-Object {
              ${'$'}i = ${'$'}info[${'$'}_.Name.ToLower()]
              ${'$'}lnk = ''; ${'$'}target = ''; ${'$'}icon = ''; ${'$'}folder = ''
              if (${'$'}i) { ${'$'}lnk = ${'$'}i[0]; ${'$'}target = ${'$'}i[1]; ${'$'}icon = ${'$'}i[2]; ${'$'}folder = ${'$'}i[3] }
              ${'$'}png = ShellPng ('shell:AppsFolder\' + ${'$'}_.AppID)
              if (-not ${'$'}png -and ${'$'}lnk) { ${'$'}png = IconPng ${'$'}lnk ${'$'}target ${'$'}icon }
              if (-not ${'$'}png -and ${'$'}lnk) { ${'$'}png = ShellPng ${'$'}lnk }
              if (-not ${'$'}png) { ${'$'}png = InfoPng ('shell:AppsFolder\' + ${'$'}_.AppID) }
              if (-not ${'$'}png -and ${'$'}lnk) { ${'$'}png = InfoPng ${'$'}lnk }
              'APP|' + ${'$'}_.Name + '|' + ${'$'}_.AppID + '|' + ${'$'}target + '|' + (Logo ${'$'}_.AppID) + '|' + ${'$'}png + '|' + ${'$'}folder + '|' + ${'$'}lnk
            }
        """.trimIndent()
        val out = Win.powershell(script, timeoutSec = 420).out
        val apps = out.lines().filter { it.startsWith("APP|") }.mapNotNull { line ->
            val p = line.split('|')
            if (p.size < 3) return@mapNotNull null
            val name = p[1].trim(); val id = p[2].trim()
            val target = p.getOrNull(3)?.trim().orEmpty()
            val logo = p.getOrNull(4)?.trim().orEmpty()
            val png = p.getOrNull(5)?.trim().orEmpty()
            val folder = p.getOrNull(6)?.trim().orEmpty()
            val lnk = p.getOrNull(7)?.trim().orEmpty()
            if (id.isEmpty() || !isProgram(name, id, target, folder)) return@mapNotNull null
            val exe = target.takeIf { it.endsWith(".exe", true) }?.let { File(it).name.lowercase() }
            App(name, id, exe, lnk.takeIf { it.isNotEmpty() }?.let { File(it) }, target, logo, png)
        }.distinctBy { it.name.lowercase() }.sortedBy { it.name.lowercase() }
        list = apps
        return apps
    }

    /** Accesos directos de programas del escritorio de Windows (sin archivos ni carpetas). */
    class Shortcut(val name: String, val file: File, val exe: String?, val target: String = "", val png: String = "") {
        val icon: Icon? by lazy { iconFor(target, file, null, png) }
        val isYoutube get() = name.lowercase().contains("youtube")
    }

    @Volatile var desktop: List<Shortcut> = emptyList()
        private set

    fun loadDesktop(): List<Shortcut> {
        if (!Win.isWindows) return emptyList()
        val script = """
            [Console]::OutputEncoding = [Text.Encoding]::UTF8
            ${'$'}sh = New-Object -ComObject WScript.Shell
            $ICON_FN
            foreach (${'$'}d in @([Environment]::GetFolderPath('Desktop'), [Environment]::GetFolderPath('CommonDesktopDirectory'))) {
              Get-ChildItem -Path ${'$'}d -Filter *.lnk -ErrorAction SilentlyContinue | ForEach-Object {
                ${'$'}t = ''; ${'$'}ic = ''
                try { ${'$'}sc = ${'$'}sh.CreateShortcut(${'$'}_.FullName); ${'$'}t = ${'$'}sc.TargetPath; ${'$'}ic = ${'$'}sc.IconLocation } catch {}
                ${'$'}png = ShellPng ${'$'}_.FullName
                if (-not ${'$'}png) { ${'$'}png = IconPng ${'$'}_.FullName ${'$'}t ${'$'}ic }
                if (-not ${'$'}png) { ${'$'}png = InfoPng ${'$'}_.FullName }
                'LNK|' + ${'$'}_.BaseName + '|' + ${'$'}_.FullName + '|' + ${'$'}t + '|' + ${'$'}png
              }
            }
        """.trimIndent()
        val list = Win.powershell(script, timeoutSec = 240).out.lines().filter { it.startsWith("LNK|") }.mapNotNull { line ->
            val p = line.split('|')
            if (p.size < 3) return@mapNotNull null
            val name = p[1].trim(); val path = p[2].trim(); val target = p.getOrNull(3)?.trim().orEmpty()
            val png = p.getOrNull(4)?.trim().orEmpty()
            if (name.equals("Vida Saludable", true) || name.equals("Crece TV", true)) return@mapNotNull null
            if (!isProgram(name, "", target, "")) return@mapNotNull null
            Shortcut(name, File(path), target.takeIf { it.endsWith(".exe", true) }?.let { File(it).name.lowercase() }, target, png)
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
