package com.vidasaludable.app

import android.speech.tts.TextToSpeech
import android.speech.tts.Voice as TtsVoice
import java.util.Locale

/**
 * Voz más natural para hablarle al usuario: elige la mejor voz en español instalada,
 * habla un poco más despacio y limpia el texto (HTML, enlaces, emojis, símbolos) para que no se trabe.
 */
object Voice {

    /** Configura el motor con la voz en español de mejor calidad que haya en el teléfono. */
    fun setup(t: TextToSpeech) {
        val best = try {
            t.voices.orEmpty()
                .filter { it.locale.language == "es" && !it.features.orEmpty().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) }
                .maxByOrNull { score(it) }
        } catch (_: Exception) { null }
        val ok = best != null && t.setVoice(best) == TextToSpeech.SUCCESS
        if (!ok && t.setLanguage(Locale("es", "CO")) < TextToSpeech.LANG_AVAILABLE) t.setLanguage(Locale("es"))
        t.setSpeechRate(0.9f)
        t.setPitch(1.0f)
    }

    private fun score(v: TtsVoice): Int {
        var s = v.quality // 100..500
        s += when (v.locale.country) { "CO" -> 60; "US", "MX" -> 50; "419" -> 50; "ES" -> 30; else -> 0 }
        if (!v.isNetworkConnectionRequired) s += 40 // funciona sin internet y no se corta
        if (v.latency <= TtsVoice.LATENCY_NORMAL) s += 10
        return s
    }

    /** Habla el texto frase por frase, con pausas cortas, para que suene menos robótico. */
    fun say(t: TextToSpeech, text: String, id: String) {
        val parts = clean(text).split(Regex("(?<=[.!?¿¡:;])\\s+")).map { it.trim() }.filter { it.isNotEmpty() }
        t.stop()
        parts.forEachIndexed { i, p ->
            t.speak(p, TextToSpeech.QUEUE_ADD, null, "$id-$i")
            if (i < parts.lastIndex) t.playSilentUtterance(350, TextToSpeech.QUEUE_ADD, "$id-p$i")
        }
    }

    /** Quita lo que el motor de voz lee mal: HTML de Google Calendar, enlaces, emojis, símbolos y MAYÚSCULAS. */
    fun clean(raw: String): String {
        var s = raw
            .replace(Regex("(?i)<br\\s*/?>|</p>|</li>|</div>"), ". ")
            .replace(Regex("<[^>]+>"), " ")
            .replace("&nbsp;", " ").replace("&amp;", " y ").replace(Regex("&[a-zA-Z#0-9]+;"), " ")
            .replace(Regex("(?i)\\b(https?://|www\\.)\\S+"), " ")
            .replace(Regex("\\S+@\\S+\\.\\S+"), " ")
            .replace(Regex("[\\p{So}\\p{Cn}\\p{Cs}\\x{FE0F}\\x{200D}]"), " ")
            .replace(Regex("[*_#~`|<>\\[\\]{}^=\\\\]"), " ")
            .replace("&", " y ").replace("+", " más ").replace("%", " por ciento ")
            .replace(Regex("(?<=\\p{L})/(?=\\p{L})"), " o ")
            .replace("/", " ")
            .replace(Regex("\\s*[-–—•]+\\s+"), ", ")
            .replace(Regex("\\n+"), ". ")
        // Palabras en MAYÚSCULAS se deletrean letra por letra: pasarlas a minúsculas (salvo siglas cortas).
        s = Regex("\\b\\p{Lu}{4,}\\b").replace(s) { it.value.lowercase() }
        s = s.replace(Regex("([.!?,;:])\\s*(?:[.!?,;:]\\s*)+"), "$1 ")
            .replace(Regex("\\s+"), " ").replace(Regex(" ([.,;:!?])"), "$1").trim()
        return s
    }
}
