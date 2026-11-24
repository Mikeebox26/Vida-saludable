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

    fun resetKeywords() = sp.edit().remove("keywords").apply()

    /** Clave de GitHub de solo lectura para descargar actualizaciones del repositorio privado. */
    var githubToken: String?
        get() = sp.getString("github_token", null)
        set(v) = sp.edit().putString("github_token", v).apply()

    /** Hasta cuándo el guardián deja pasar el instalador (durante una actualización). */
    /** Unos minutos para elegir Vida Saludable como pantalla de inicio sin que el guardián tape Ajustes. */
    var homeSetupUntil: Long
        get() = sp.getLong("home_setup_until", 0L)
        set(v) = sp.edit().putLong("home_setup_until", v).apply()

    var allowInstallerUntil: Long
        get() = sp.getLong("allow_installer_until", 0L)
        set(v) = sp.edit().putLong("allow_installer_until", v).apply()

    /** Límite diario por app en minutos (paquete -> minutos). */
    var limits: Map<String, Int>
        get() = (sp.getString("limits", "") ?: "").split(";").mapNotNull {
            val parts = it.split("=")
            if (parts.size == 2) parts[1].toIntOrNull()?.let { m -> parts[0] to m } else null
        }.toMap()
        set(v) = sp.edit().putString("limits", v.entries.joinToString(";") { "${it.key}=${it.value}" }).apply()

    /** Día (aaaa-mm-dd) en que se activó el modo investigación. */
    var researchDay: String
        get() = sp.getString("research_day", "") ?: ""
        set(v) = sp.edit().putString("research_day", v).apply()

    /** Día en que el usuario terminó el modo investigación con su PIN: ese día no vuelve a empezar solo. */
    var researchEndedDay: String
        get() = sp.getString("research_ended_day", "") ?: ""
        set(v) = sp.edit().putString("research_ended_day", v).apply()

    /** App que agotó su tiempo y activó el modo investigación. */
    var researchTrigger: String
        get() = sp.getString("research_trigger", "") ?: ""
        set(v) = sp.edit().putString("research_trigger", v).apply()

    /** Qué sigue funcionando en modo investigación: 0 llamadas+mensajes+bancos+mapas, 1 llamadas+bancos, 2 solo navegador. */
    var exceptionsMode: Int
        get() = sp.getInt("exceptions_mode", 0)
        set(v) = sp.edit().putInt("exceptions_mode", v).apply()

    /** Apps que Vida Saludable puso en pausa (control total). */
    var suspended: Set<String>
        get() = HashSet(sp.getStringSet("suspended", emptySet()) ?: emptySet())
        set(v) = sp.edit().putStringSet("suspended", HashSet(v)).apply()

    /** Agenda con alarma activada. */
    var agendaEnabled: Boolean
        get() = sp.getBoolean("agenda_enabled", false)
        set(v) = sp.edit().putBoolean("agenda_enabled", v).apply()

    /** Último evento que ya sonó (id@inicio), para no repetirlo. */
    /** Alarmas que ya sonaron ("idEvento@inicio"). Evita que un evento vuelva a sonar. */
    var firedEvents: Set<String>
        get() = HashSet(sp.getStringSet("fired_events", emptySet()) ?: emptySet())
        set(v) = sp.edit().putStringSet("fired_events", HashSet(v)).apply()

    var lastFiredEvent: String
        get() = sp.getString("last_fired_event", "") ?: ""
        set(v) = sp.edit().putString("last_fired_event", v).apply()

    /** Evento en pantalla esperando el check (título, descripción, lugar, inicio). null = ninguno. */
    var activeEvent: String?
        get() = sp.getString("active_event", null)
        set(v) = sp.edit().putString("active_event", v).apply()

    var activeEventSince: Long
        get() = sp.getLong("active_event_since", 0L)
        set(v) = sp.edit().putLong("active_event_since", v).apply()

    /** Inicio del compromiso de 30 días (incógnito y anti desinstalación). 0 = aún no empieza. */
    var commitmentStart: Long
        get() = sp.getLong("commitment_start", 0L)
        set(v) = sp.edit().putLong("commitment_start", v).apply()

    var commitmentEndedHandled: Boolean
        get() = sp.getBoolean("commitment_ended", false)
        set(v) = sp.edit().putBoolean("commitment_ended", v).apply()

    /** La alarma de la agenda salta a la hora del recordatorio del calendario (la notificación), no solo al inicio. */
    var alarmAtReminder: Boolean
        get() = sp.getBoolean("alarm_at_reminder", true)
        set(v) = sp.edit().putBoolean("alarm_at_reminder", v).apply()

    /** Sonido de la alarma (tono del teléfono o canción elegida). null = alarma del sistema. */
    var alarmSound: String?
        get() = sp.getString("alarm_sound", null)
        set(v) = sp.edit().putString("alarm_sound", v).apply()

    var alarmSoundName: String?
        get() = sp.getString("alarm_sound_name", null)
        set(v) = sp.edit().putString("alarm_sound_name", v).apply()

    /** Nombre del usuario: la voz de la agenda lo saluda por su nombre. */
    var userName: String
        get() = sp.getString("user_name", "") ?: ""
        set(v) = sp.edit().putString("user_name", v.trim()).apply()

    var askedName: Boolean
        get() = sp.getBoolean("asked_name", false)
        set(v) = sp.edit().putBoolean("asked_name", v).apply()

    /** Limpiar mi algoritmo: tocar "No me interesa" en publicaciones de estos temas, en todas las redes. */
    var cleanAlgorithm: Boolean
        get() = sp.getBoolean("clean_algorithm", true)
        set(v) = sp.edit().putBoolean("clean_algorithm", v).apply()

    /** Temas que SÍ quiero ver: se buscan solos en YouTube, Instagram, TikTok y Facebook para entrenar el algoritmo. */
    var wantTopics: Set<String>
        get() = HashSet(sp.getStringSet("want_topics", emptySet()) ?: emptySet())
        set(v) = sp.edit().putStringSet("want_topics", HashSet(v)).apply()

    /** Al abrir una red social (cada 3 horas como máximo) se abre la búsqueda de uno de mis temas. */
    var trainAlgorithm: Boolean
        get() = sp.getBoolean("train_algorithm", true)
        set(v) = sp.edit().putBoolean("train_algorithm", v).apply()

    var trainIndex: Int
        get() = sp.getInt("train_index", 0)
        set(v) = sp.edit().putInt("train_index", v).apply()

    var cleanTopics: Set<String>
        get() = HashSet(sp.getStringSet("clean_topics", emptySet()) ?: emptySet())
        set(v) = sp.edit().putStringSet("clean_topics", HashSet(v)).apply()

    /** YouTube Shorts bloqueados: al entrar se sale y se busca un tema sano. Apagarlo pide PIN. */
    var blockShorts: Boolean
        get() = sp.getBoolean("block_shorts", true)
        set(v) = sp.edit().putBoolean("block_shorts", v).apply()

    /** Revisar las fotos nuevas de WhatsApp y apartar las sexuales. */
    var mediaGuard: Boolean
        get() = sp.getBoolean("media_guard", false)
        set(v) = sp.edit().putBoolean("media_guard", v).apply()

    /** Modo estricto: también aparta fotos "provocativas" (ropa interior, poses), no solo desnudos. */
    var mediaStrict: Boolean
        get() = sp.getBoolean("media_strict", false)
        set(v) = sp.edit().putBoolean("media_strict", v).apply()

    /** Hasta qué fecha (segundos, como MediaStore) ya se revisaron las fotos. */
    var mediaLastScan: Long
        get() = sp.getLong("media_last_scan", 0L)
        set(v) = sp.edit().putLong("media_last_scan", v).apply()

    /** Fotos revisadas y apartadas (contadores para la pantalla). */
    var mediaChecked: Int
        get() = sp.getInt("media_checked", 0)
        set(v) = sp.edit().putInt("media_checked", v).apply()

    var mediaRemoved: Int
        get() = sp.getInt("media_removed", 0)
        set(v) = sp.edit().putInt("media_removed", v).apply()

    /** Turno del próximo tema sano que se busca en YouTube. */
    var healthyIndex: Int
        get() = sp.getInt("healthy_index", 0)
        set(v) = sp.edit().putInt("healthy_index", v).apply()

    /** Protección en pausa con el PIN (o no hay PIN que la proteja). */
    val isPaused: Boolean get() = System.currentTimeMillis() < unlockedUntil

    /** True cuando cambiar algo sensible debe pedir el PIN. */
    val needsPin: Boolean get() = hasPin && !isPaused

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
        const val EVENT_WAIT_MS = 2 * 60 * 1000L
        const val UNLOCK_WAIT_MS = 24 * 60 * 60 * 1000L
        const val DEFAULT_KEYWORDS = "porn,porno,xxx,hentai,nsfw,desnuda,desnudas,nudes,onlyfans,xvideos,xnxx,pornhub"
    }
}
