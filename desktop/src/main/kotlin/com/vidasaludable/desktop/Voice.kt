package com.vidasaludable.desktop

/** Voz de Windows (System.Speech), en español si hay una voz instalada. */
object Voice {

    @Volatile private var speaking: Process? = null

    fun say(text: String) {
        Thread { sayAndWait(text) }.apply { isDaemon = true; start() }
    }

    /** Calla la voz si está hablando. */
    fun stop() { speaking?.destroy() }

    /** Habla y espera a que termine (la conversación de la esfera espera antes de volver a escuchar). */
    fun sayAndWait(text: String) {
        if (!Win.isWindows) return
        val clean = clean(text)
        if (clean.isBlank()) return
        run {
            speaking?.destroy()
            val script = "Add-Type -AssemblyName System.Speech; " +
                "\$s = New-Object System.Speech.Synthesis.SpeechSynthesizer; " +
                // Primero una voz de español latino (México, EE. UU., Colombia...), luego cualquier español.
                "\$es = \$s.GetInstalledVoices() | Where-Object { \$_.Enabled -and \$_.VoiceInfo.Culture.Name -like 'es*' }; " +
                "\$v = (\$es | Where-Object { \$_.VoiceInfo.Culture.Name -match '^es-(MX|US|CO|419|AR|CL|PE|VE|EC)' } | Select-Object -First 1); " +
                "if (-not \$v) { \$v = \$es | Select-Object -First 1 }; " +
                "if (\$v) { \$s.SelectVoice(\$v.VoiceInfo.Name) }; \$s.Rate = -1; \$s.Speak(\$env:VS_TEXTO)"
            try {
                val pb = ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-Command", script)
                pb.environment()["VS_TEXTO"] = clean
                val proc = pb.redirectErrorStream(true).start()
                speaking = proc
                proc.inputStream.readAllBytes(); proc.waitFor()
            } catch (e: Exception) {
                Log.w("voz: ${e.message}")
            }
        }
    }

    /** Sin enlaces, emojis ni símbolos raros, para que la voz no lea basura. */
    fun clean(text: String): String = text
        .replace(Regex("https?://\\S+"), " ")
        .replace(Regex("[^\\p{L}\\p{N}\\s.,;:¿?¡!()-]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
        .take(400)
}
