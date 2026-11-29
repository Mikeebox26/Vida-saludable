package com.vidasaludable.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.media.AudioAttributes
import android.media.Ringtone
import android.net.Uri
import android.media.RingtoneManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.WindowManager
import android.widget.LinearLayout
import com.vidasaludable.app.Ui.dp
import com.vidasaludable.app.Ui.label
import com.vidasaludable.app.Ui.primaryButton
import java.text.DateFormat
import java.util.Date

/**
 * Alarma a pantalla completa de un evento del calendario. Lee el evento en voz alta y no deja
 * salir hasta marcar el check, que solo se habilita pasado el tiempo de espera.
 */
class EventAlarmActivity : Activity(), TextToSpeech.OnInitListener {

    private lateinit var prefs: Prefs
    private var tts: TextToSpeech? = null
    private var ringtone: Ringtone? = null
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var title: String
    private lateinit var description: String
    private var waitMs = Prefs.EVENT_WAIT_MS

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        @Suppress("DEPRECATION")
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
            WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        @Suppress("DEPRECATION")
        window.statusBarColor = Color.parseColor(Ui.GREEN_DARK)

        val parts = (prefs.activeEvent ?: "Evento\u001F\u001F\u001F0").split("\u001F")
        title = parts.getOrElse(0) { "Evento" }
        description = parts.getOrElse(1) { "" }
        val location = parts.getOrElse(2) { "" }
        val begin = parts.getOrElse(3) { "0" }.toLongOrNull() ?: 0L
        if (intent.getBooleanExtra(EXTRA_TEST, false)) waitMs = 15_000L

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = Ui.gradient(0f)
            setPadding(dp(28), dp(48), dp(28), dp(48))
        }
        box.addView(label(emojiFor("$title $description"), 72f, "#FFFFFF").apply { gravity = Gravity.CENTER })
        box.addView(label(if (prefs.userName.isNotBlank()) "${prefs.userName}, es hora de" else "Es hora de", 18f, "#E0F2F1").apply { gravity = Gravity.CENTER; setPadding(0, dp(16), 0, 0) })
        box.addView(label(title, 32f, "#FFFFFF", bold = true).apply { gravity = Gravity.CENTER; setPadding(0, dp(4), 0, dp(12)) })
        if (begin > 0) box.addView(label(DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(begin)) +
            if (location.isNotBlank()) " · $location" else "", 16f, "#E0F2F1").apply { gravity = Gravity.CENTER })
        if (description.isNotBlank()) box.addView(label(description, 17f, "#FFFFFF").apply {
            gravity = Gravity.CENTER; setPadding(0, dp(16), 0, 0)
        })
        val countdown = label("", 16f, "#FFFFFF", bold = true).apply { gravity = Gravity.CENTER; setPadding(0, dp(32), 0, 0) }
        box.addView(countdown)
        val check = primaryButton("✓  Ya lo estoy haciendo") { done() }.apply {
            isEnabled = false
            alpha = 0.5f
        }
        box.addView(check)
        box.addView(primaryButton("Llamada de emergencia", filled = false) {
            try { stopLockTask() } catch (_: Exception) {}
            startActivity(Intent(Intent.ACTION_DIAL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        })
        setContentView(box)

        val since = prefs.activeEventSince.takeIf { it > 0 } ?: System.currentTimeMillis()
        val tick = object : Runnable {
            override fun run() {
                val left = waitMs - (System.currentTimeMillis() - since)
                if (left <= 0) {
                    countdown.text = "Ya puedes marcarlo cuando empieces."
                    check.isEnabled = true
                    check.alpha = 1f
                } else {
                    val s = left / 1000
                    countdown.text = "Podrás marcar el check en %d:%02d".format(s / 60, s % 60)
                    handler.postDelayed(this, 1000)
                }
            }
        }
        tick.run()

        tts = TextToSpeech(this, this)
        startAlarmSound()
        if (Owner.isOwner(this)) try { startLockTask() } catch (_: Exception) {}
    }

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) return
        val t = tts ?: return
        Voice.setup(t)
        var first = true
        val speak = object : Runnable {
            override fun run() {
                val name = prefs.userName.trim()
                // La primera vez saluda y lee el evento; luego solo un recordatorio corto cada 3 minutos.
                val text = if (first) {
                    (if (name.isNotBlank()) "Hola, $name. ¿Cómo estás? " else "Hola. ") +
                        "Es hora de: $title. " + description.take(300)
                } else {
                    (if (name.isNotBlank()) "$name, " else "") + "recuerda: es hora de $title."
                }
                first = false
                Voice.say(t, text, "evento")
                handler.postDelayed(this, REPEAT_MS)
            }
        }
        handler.postDelayed(speak, if (prefs.alarmSound != null) SOUND_MS_CUSTOM + 1_000 else 6_000)
    }

    private var player: android.media.MediaPlayer? = null

    /** Suena el tono elegido (o una canción del teléfono) durante unos segundos; luego habla la voz. */
    private fun startAlarmSound() {
        val custom = prefs.alarmSound
        val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
        if (custom != null) {
            try {
                player = android.media.MediaPlayer().apply {
                    setAudioAttributes(attrs)
                    setDataSource(this@EventAlarmActivity, Uri.parse(custom))
                    isLooping = true
                    prepare()
                    start()
                }
                handler.postDelayed({ try { player?.stop() } catch (_: Exception) {} }, SOUND_MS_CUSTOM)
                return
            } catch (_: Exception) { player = null }
        }
        try {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            ringtone = RingtoneManager.getRingtone(this, uri)?.apply {
                audioAttributes = attrs
                play()
            }
            handler.postDelayed({ ringtone?.stop() }, 5_000)
        } catch (_: Exception) {}
    }

    private fun done() {
        prefs.activeEvent = null
        prefs.activeEventSince = 0
        Agenda.clearNotification(this)
        try { stopLockTask() } catch (_: Exception) {}
        finish()
    }

    @Deprecated("API de Activity")
    override fun onBackPressed() {
        // No se sale con "atrás": hay que marcar el check.
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        ringtone?.stop()
        try { player?.release() } catch (_: Exception) {}
        tts?.shutdown()
        super.onDestroy()
    }

    private fun emojiFor(text: String): String {
        val t = text.lowercase()
        return when {
            listOf("estudi", "clase", "leer", "tarea", "investig", "curso").any { t.contains(it) } -> "📚"
            listOf("gym", "gimnasio", "ejercicio", "correr", "entren", "deporte").any { t.contains(it) } -> "🏋️"
            listOf("trabaj", "reunión", "reunion", "oficina", "proyecto").any { t.contains(it) } -> "💼"
            listOf("dormir", "descans", "siesta").any { t.contains(it) } -> "😴"
            listOf("comer", "almuerzo", "desayuno", "cena").any { t.contains(it) } -> "🍽️"
            listOf("orar", "oración", "misa", "medit").any { t.contains(it) } -> "🙏"
            listOf("médico", "medico", "cita", "doctor").any { t.contains(it) } -> "🩺"
            else -> "⏰"
        }
    }

    companion object {
        const val EXTRA_TEST = "test"
        private const val SOUND_MS_CUSTOM = 20_000L
        private const val REPEAT_MS = Shared.REMIND_MS
        fun intent(context: Context, test: Boolean = false) = Intent(context, EventAlarmActivity::class.java)
            .putExtra(EXTRA_TEST, test)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }
}
