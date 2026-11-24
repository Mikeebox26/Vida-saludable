package com.vidasaludable.app

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Calendar

/**
 * Información para los widgets de la pantalla de inicio: clima, vasos de agua y la voz.
 * Las rutinas vienen de Routine. Todo se calcula en el teléfono. Solo el clima sale a internet
 * (Open-Meteo, sin cuenta), con una ubicación redondeada a unos 10 km.
 */
object HomeInfo {

    // ---------- Agua ----------

    /** Meta de vasos (250 ml) de hoy: 8, y más si hace calor. */
    fun glassesGoal(c: Context, w: Weather?): Int = when {
        w == null -> 8
        w.max >= 30 -> 11
        w.max >= 28 -> 10
        else -> 8
    }

    private fun today() = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())

    fun glasses(c: Context): Int {
        val sp = sp(c)
        return if (sp.getString("agua_dia", "") == today()) sp.getInt("agua_vasos", 0) else 0
    }

    fun addGlass(c: Context): Int {
        val n = glasses(c) + 1
        sp(c).edit().putString("agua_dia", today()).putInt("agua_vasos", n).apply()
        return n
    }

    // ---------- Clima ----------

    class Weather(val temp: Int, val code: Int, val max: Int, val min: Int, val rain: Int, val at: Long) {
        val emoji get() = when (code) {
            0 -> "☀️"; 1, 2 -> "🌤️"; 3 -> "☁️"; 45, 48 -> "🌫️"
            in 51..67, in 80..82 -> "🌧️"; in 71..77, 85, 86 -> "❄️"; in 95..99 -> "⛈️"; else -> "🌡️"
        }
        val text get() = when (code) {
            0 -> "Despejado"; 1 -> "Casi despejado"; 2 -> "Parcialmente nublado"; 3 -> "Nublado"
            45, 48 -> "Neblina"; in 51..57 -> "Llovizna"; in 61..67 -> "Lluvia"; in 71..77 -> "Nieve"
            in 80..82 -> "Aguaceros"; 85, 86 -> "Nieve"; in 95..99 -> "Tormenta"; else -> ""
        }
    }

    private fun sp(c: Context) = c.getSharedPreferences("inicio", Context.MODE_PRIVATE)

    fun cachedWeather(c: Context): Weather? {
        val s = sp(c).getString("clima_json", null) ?: return null
        return try { parse(JSONObject(s), sp(c).getLong("clima_at", 0)) } catch (_: Exception) { null }
    }

    fun weatherIsFresh(c: Context) = System.currentTimeMillis() - sp(c).getLong("clima_at", 0) < 30 * 60_000L

    fun saveLocation(c: Context, lat: Double, lon: Double) {
        // Redondeada a 1 decimal (unos 10 km): suficiente para el clima y no revela dónde vives.
        sp(c).edit().putFloat("lat", (Math.round(lat * 10) / 10.0).toFloat())
            .putFloat("lon", (Math.round(lon * 10) / 10.0).toFloat()).apply()
    }

    fun hasLocation(c: Context) = sp(c).contains("lat")

    /** Descarga el clima (llamar fuera del hilo principal). */
    fun fetchWeather(c: Context): Weather? {
        val sp = sp(c)
        if (!sp.contains("lat")) return null
        val lat = sp.getFloat("lat", 0f); val lon = sp.getFloat("lon", 0f)
        return try {
            val url = URL(
                "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                    "&current=temperature_2m,weather_code" +
                    "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max" +
                    "&timezone=auto&forecast_days=1"
            )
            val con = (url.openConnection() as HttpURLConnection).apply { connectTimeout = 8000; readTimeout = 8000 }
            val body = con.inputStream.bufferedReader().use { it.readText() }
            con.disconnect()
            val json = JSONObject(body)
            val now = System.currentTimeMillis()
            val w = parse(json, now)
            sp.edit().putString("clima_json", body).putLong("clima_at", now).apply()
            w
        } catch (_: Exception) { null }
    }

    private fun parse(j: JSONObject, at: Long): Weather {
        val cur = j.getJSONObject("current")
        val d = j.getJSONObject("daily")
        return Weather(
            Math.round(cur.getDouble("temperature_2m")).toInt(),
            cur.getInt("weather_code"),
            Math.round(d.getJSONArray("temperature_2m_max").getDouble(0)).toInt(),
            Math.round(d.getJSONArray("temperature_2m_min").getDouble(0)).toInt(),
            d.getJSONArray("precipitation_probability_max").optInt(0, 0),
            at,
        )
    }

    fun weatherAdvice(w: Weather): String? = when {
        w.rain >= 50 -> "☔ ${w.rain}% de probabilidad de lluvia hoy: lleva paraguas o chaqueta."
        w.max >= 30 -> "🥵 Hace mucho calor: toma agua cada hora y busca la sombra."
        w.max >= 28 -> "Hace calor: toma más agua de lo normal."
        w.temp <= 12 -> "🧣 Hace frío: abrígate y prefiere una bebida caliente sin azúcar."
        else -> null
    }

    // ---------- Voz: solo a media mañana, mediodía y media tarde ----------

    /** Horas de la voz (hora, minuto). */
    val VOICE_TIMES = listOf(10 to 0, 12 to 30, 16 to 0)

    var Context.voiceOn: Boolean
        get() = sp(this).getBoolean("voz", true)
        set(v) { sp(this).edit().putBoolean("voz", v).apply() }

    /** Programa la próxima alarma de la voz. */
    fun scheduleVoice(c: Context) {
        val am = c.getSystemService(android.app.AlarmManager::class.java) ?: return
        val pi = android.app.PendingIntent.getBroadcast(
            c, 7401, android.content.Intent(c, HomeVoiceReceiver::class.java),
            android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val now = System.currentTimeMillis()
        val next = (0..1).flatMap { d ->
            VOICE_TIMES.map { (h, m) ->
                Calendar.getInstance().apply {
                    add(Calendar.DAY_OF_YEAR, d)
                    set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, m); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
                }.timeInMillis
            }
        }.filter { it > now + 5_000 }.minOrNull() ?: return
        try {
            am.setExactAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP, next, pi)
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP, next, pi)
        }
    }

    /** Frase de rutinas para la voz: cuántas van y cuál sigue. */
    fun routineSpeech(c: Context): String {
        val (done, total) = Routine.progress(c)
        val next = Routine.nextToday(c)
        val sb = StringBuilder()
        sb.append("Llevas ${Routine.cleanDays(c)} días limpio. Hoy has hecho $done de $total rutinas. ")
        if (next != null) sb.append("La próxima es a las ${next.time}: ${next.title}. ")
        sb.append("Toma un vaso de agua.")
        return sb.toString()
    }

    /** Frase del clima para la voz. */
    fun weatherSpeech(w: Weather?): String {
        if (w == null || System.currentTimeMillis() - w.at > 6 * 3_600_000L) return ""
        val sb = StringBuilder("Ahora hace ${w.temp} grados, ${w.text.lowercase()}. ")
        weatherAdvice(w)?.let { sb.append(it.dropWhile { ch -> !ch.isLetter() }).append(' ') }
        return sb.toString()
    }
}

/**
 * A las 10:00, 12:30 y 16:00 la voz da el resumen del momento: clima, agua, próxima rutina y agenda.
 * No habla si el teléfono está en silencio o en una llamada.
 */
class HomeVoiceReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: android.content.Intent) {
        val c = context.applicationContext
        HomeInfo.scheduleVoice(c)
        with(HomeInfo) { if (!c.voiceOn) return }
        val audio = c.getSystemService(android.media.AudioManager::class.java)
        if (audio != null && (audio.ringerMode != android.media.AudioManager.RINGER_MODE_NORMAL ||
                audio.mode == android.media.AudioManager.MODE_IN_CALL ||
                audio.mode == android.media.AudioManager.MODE_IN_COMMUNICATION)) return
        val pending = goAsync()
        Thread {
            try {
                var w = HomeInfo.cachedWeather(c)
                if (!HomeInfo.weatherIsFresh(c)) w = HomeInfo.fetchWeather(c) ?: w
                val tip = HomeInfo.routineSpeech(c)
                val now = System.currentTimeMillis()
                val next = if (Prefs(c).agendaEnabled) Agenda.today(c).firstOrNull { it.begin > now } else null
                val fmt = android.text.format.DateFormat.getTimeFormat(c)
                val text = HomeInfo.weatherSpeech(w) + tip +
                    (if (next != null) " En tu agenda: a las ${fmt.format(java.util.Date(next.begin))}, ${next.title}." else "")
                HomeVoice.say(c, text)
            } catch (_: Exception) {
            } finally { pending.finish() }
        }.start()
    }
}

/** Voz compartida del inicio (la app sigue viva por el filtro, así que puede terminar de hablar). */
object HomeVoice {
    private var tts: android.speech.tts.TextToSpeech? = null

    fun say(context: Context, text: String) {
        val c = context.applicationContext
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            tts?.shutdown()
            var engine: android.speech.tts.TextToSpeech? = null
            engine = android.speech.tts.TextToSpeech(c) { status ->
                val t = engine ?: return@TextToSpeech
                if (status != android.speech.tts.TextToSpeech.SUCCESS) return@TextToSpeech
                if (t.setLanguage(java.util.Locale("es", "CO")) < android.speech.tts.TextToSpeech.LANG_AVAILABLE)
                    t.setLanguage(java.util.Locale("es"))
                t.speak(text, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "inicio")
            }
            tts = engine
        }
    }

    fun stop() { tts?.stop() }
}
