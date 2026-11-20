package com.vidasaludable.app

import android.content.Context
import android.content.SharedPreferences
import java.security.MessageDigest

/** Ajustes guardados solo en el teléfono. */
class Prefs(context: Context) {
    private val sp: SharedPreferences =
        context.applicationContext.getSharedPreferences("vida_saludable", Context.MODE_PRIVATE)

    /** El usuario activó el filtro de sitios (VPN local). */
    var filterEnabled: Boolean
        get() = sp.getBoolean("filter_enabled", false)
        set(v) = sp.edit().putBoolean("filter_enabled", v).apply()

    /** Modo bloqueo: los ajustes que desactivan la app quedan bloqueados salvo con PIN. */
    var lockEnabled: Boolean
        get() = sp.getBoolean("lock_enabled", false)
        set(v) = sp.edit().putBoolean("lock_enabled", v).apply()

    private var pinHash: String?
        get() = sp.getString("pin_hash", null)
        set(v) = sp.edit().putString("pin_hash", v).apply()

    val hasPin: Boolean get() = pinHash != null

    fun setPin(pin: String) { pinHash = hash(pin) }

    fun checkPin(pin: String): Boolean = pinHash != null && pinHash == hash(pin)

    /** Hasta cuándo (ms) la protección está en pausa. */
    var unlockedUntil: Long
        get() = sp.getLong("unlocked_until", 0L)
        set(v) = sp.edit().putLong("unlocked_until", v).apply()

    /** Momento en que se pidió desbloqueo sin PIN (espera de 24 h). 0 = ninguno. */
    var unlockRequestedAt: Long
        get() = sp.getLong("unlock_requested_at", 0L)
        set(v) = sp.edit().putLong("unlock_requested_at", v).apply()

    /** Palabras que el usuario no quiere ver, en minúsculas. */
    var keywords: List<String>
        get() = sp.getString("keywords", DEFAULT_KEYWORDS)!!
            .split(",").map { it.trim().lowercase() }.filter { it.length >= 3 }
        set(v) = sp.edit().putString("keywords", v.joinToString(",")).apply()

    /** Clave de GitHub de solo lectura para descargar actualizaciones del repositorio privado. */
    var githubToken: String?
        get() = sp.getString("github_token", null)
        set(v) = sp.edit().putString("github_token", v).apply()

    /** Hasta cuándo el guardián deja pasar el instalador (durante una actualización). */
    var allowInstallerUntil: Long
        get() = sp.getLong("allow_installer_until", 0L)
        set(v) = sp.edit().putLong("allow_installer_until", v).apply()

    /** True cuando la protección está activa y no en pausa. */
    val isLocked: Boolean
        get() {
            if (!lockEnabled) return false
            val now = System.currentTimeMillis()
            if (now < unlockedUntil) return false
            val req = unlockRequestedAt
            if (req > 0 && now - req >= UNLOCK_WAIT_MS) {
                // Pasaron las 24 h: se abre una ventana de 15 minutos.
                unlockedUntil = now + PAUSE_MS
                unlockRequestedAt = 0
                return false
            }
            return true
        }

    private fun hash(pin: String): String {
        val d = MessageDigest.getInstance("SHA-256").digest(("vs-salt:" + pin).toByteArray())
        return d.joinToString("") { "%02x".format(it) }
    }

    companion object {
        const val PAUSE_MS = 15 * 60 * 1000L
        const val UNLOCK_WAIT_MS = 24 * 60 * 60 * 1000L
        const val DEFAULT_KEYWORDS = "porn,porno,xxx,hentai,nsfw,desnuda,desnudas,nudes,onlyfans,xvideos,xnxx,pornhub"
    }
}
