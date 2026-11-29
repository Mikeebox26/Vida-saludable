package com.vidasaludable.desktop

import com.sun.jna.platform.win32.Crypt32Util
import java.util.Base64

/**
 * Guarda claves (Gemini, Anthropic) cifradas con DPAPI de Windows: solo tu usuario en este computador puede
 * leerlas. Nunca van al código, a GitHub ni a la copia en Google.
 */
object Secret {
    private const val PREFIX = "dpapi:"

    fun protect(plain: String): String {
        if (plain.isBlank()) return ""
        return try {
            if (!Win.isWindows) return "b64:" + Base64.getEncoder().encodeToString(plain.toByteArray())
            PREFIX + Base64.getEncoder().encodeToString(Crypt32Util.cryptProtectData(plain.toByteArray(Charsets.UTF_8)))
        } catch (e: Throwable) {
            Log.w("No se pudo cifrar la clave: ${e.message}"); ""
        }
    }

    fun reveal(stored: String): String = try {
        when {
            stored.isBlank() -> ""
            stored.startsWith(PREFIX) -> String(Crypt32Util.cryptUnprotectData(Base64.getDecoder().decode(stored.removePrefix(PREFIX))), Charsets.UTF_8)
            stored.startsWith("b64:") -> String(Base64.getDecoder().decode(stored.removePrefix("b64:")))
            else -> stored // guardada antes sin cifrar
        }
    } catch (e: Throwable) {
        Log.w("No se pudo leer la clave guardada: ${e.message}"); ""
    }
}
