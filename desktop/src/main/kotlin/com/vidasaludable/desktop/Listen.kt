package com.vidasaludable.desktop

/**
 * Escucha una frase por el micrófono con el reconocimiento de voz de Windows (System.Speech), en español
 * si está instalado. Devuelve el texto, "" si no oyó nada, o null si no hay reconocimiento de voz.
 */
object Listen {

    class NoRecognizer(msg: String) : Exception(msg)

    @Volatile private var current: Process? = null

    fun stop() { current?.destroy() }

    private val SCRIPT = """
        [Console]::OutputEncoding = [Text.Encoding]::UTF8
        Add-Type -AssemblyName System.Speech
        ${'$'}all = [System.Speech.Recognition.SpeechRecognitionEngine]::InstalledRecognizers()
        ${'$'}ri = ${'$'}all | Where-Object { ${'$'}_.Culture.Name -like 'es*' } | Select-Object -First 1
        if (-not ${'$'}ri) { 'NOES|' + ((${'$'}all | ForEach-Object { ${'$'}_.Culture.Name }) -join ','); exit }
        ${'$'}rec = New-Object System.Speech.Recognition.SpeechRecognitionEngine(${'$'}ri)
        ${'$'}rec.LoadGrammar((New-Object System.Speech.Recognition.DictationGrammar))
        try { ${'$'}rec.SetInputToDefaultAudioDevice() } catch { 'NOMIC|'; exit }
        ${'$'}rec.InitialSilenceTimeout = [TimeSpan]::FromSeconds(8)
        ${'$'}rec.EndSilenceTimeout = [TimeSpan]::FromSeconds(1.2)
        ${'$'}r = ${'$'}rec.Recognize([TimeSpan]::FromSeconds(20))
        if (${'$'}r) { 'TXT|' + ${'$'}r.Text } else { 'NADA|' }
    """.trimIndent()

    /** Bloquea hasta que la persona termina de hablar (o 20 s). */
    fun once(): String {
        if (!Win.isWindows) throw NoRecognizer("La voz solo funciona en Windows.")
        val pb = ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-Command", SCRIPT)
            .redirectErrorStream(true)
        val p = pb.start()
        current = p
        val out = p.inputStream.bufferedReader(Charsets.UTF_8).readText()
        p.waitFor()
        current = null
        val line = out.lines().firstOrNull { it.startsWith("TXT|") || it.startsWith("NADA|") || it.startsWith("NOES|") || it.startsWith("NOMIC|") }
            ?: return ""
        return when {
            line.startsWith("TXT|") -> line.removePrefix("TXT|").trim()
            line.startsWith("NOES|") -> throw NoRecognizer(
                "Windows no tiene el reconocimiento de voz en español. Instálalo en Configuración > Hora e idioma > " +
                    "Idioma y región > Español > Opciones > Voz (o escríbeme por ahora).")
            line.startsWith("NOMIC|") -> throw NoRecognizer("No encuentro el micrófono. Revisa que esté conectado y permitido para apps de escritorio.")
            else -> ""
        }
    }
}
