package com.vidasaludable.desktop

/** Voz de Windows (System.Speech), en español si hay una voz instalada. */
object Voice {

    @Volatile private var speaking: Process? = null

    fun say(text: String) {
        if (!Win.isWindows) return
        val clean = clean(text)
        if (clean.isBlank()) return
        Thread {
            speaking?.destroy()
            val script = "Add-Type -AssemblyName System.Speech; " +
                "\$s = New-Object System.Speech.Synthesis.SpeechSynthesizer; " +
                "\$v = \$s.GetInstalledVoices() | Where-Object { \$_.Enabled -and \$_.VoiceInfo.Culture.Name -like 'es*' } | Select-Object -First 1; " +
                "if (\$v) { \$s.SelectVoice(\$v.VoiceInfo.Name) }; \$s.Rate = -1; \$s.Speak(\$env:VS_TEXTO)"
            try {
                val pb = ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-Command", script)
                pb.environment()["VS_TEXTO"] = clean
                speaking = pb.redirectErrorStream(true).start().also { it.inputStream.readAllBytes(); it.waitFor() }
            } catch (e: Exception) {
                Log.w("voz: ${e.message}")
            }
        }.apply { isDaemon = true; start() }
    }

    /** Sin enlaces, emojis ni símbolos raros, para que la voz no lea basura. */
    fun clean(text: String): String = text
        .replace(Regex("https?://\\S+"), " ")
        .replace(Regex("[^\\p{L}\\p{N}\\s.,;:¿?¡!()-]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
        .take(400)
}
