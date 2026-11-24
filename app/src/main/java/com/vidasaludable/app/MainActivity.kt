package com.vidasaludable.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.NotificationManager
import android.net.Uri
import android.provider.Settings
import android.text.InputType
import android.widget.EditText
import android.widget.Toast
import java.text.DateFormat
import java.util.Date
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import com.vidasaludable.app.Ui.card
import com.vidasaludable.app.Ui.cardHeader
import com.vidasaludable.app.Ui.dp
import com.vidasaludable.app.Ui.label
import com.vidasaludable.app.Ui.primaryButton

/** Pantalla de inicio: acceso a Filtros y a Uso del tiempo. */
class MainActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var content: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SafeReset.applyOnce(this)
        prefs = Prefs(this)
        @Suppress("DEPRECATION")
        window.statusBarColor = Color.parseColor(Ui.GREEN_DARK)
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 2)
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(32))
        }
        setContentView(ScrollView(this).apply {
            setBackgroundColor(Color.parseColor(Ui.BG))
            addView(content)
        })
    }

    override fun onResume() {
        super.onResume()
        Thread { try { Commitment.check(this) } catch (_: Exception) {} }.start()
        render()
        if (!prefs.askedName) askName()
    }

    private fun render() {
        content.removeAllViews()

        // Cabecera
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.gradient(dp(24).toFloat())
            setPadding(dp(20), dp(24), dp(20), dp(22))
        }
        head.addView(label("🌿  Vida Saludable", 26f, "#FFFFFF", bold = true))
        head.addView(label((if (prefs.userName.isNotBlank()) "Hola, ${prefs.userName}. " else "") + "Tu tiempo y tu mente, de vuelta en tus manos.", 15f, "#E0F2F1").apply {
            setPadding(0, dp(6), 0, 0)
        })
        content.addView(head)

        // Modo investigación activo
        if (Usage.isResearchMode(prefs)) {
            val banner = card().apply { background = Ui.rounded(Ui.AMBER_BG, dp(20).toFloat(), "#FFCC80", dp(1)) }
            banner.addView(label("📚  Modo investigación activo", 17f, Ui.AMBER, bold = true))
            banner.addView(label(
                (if (prefs.researchTrigger == packageName) "Lo activaste tú." else "Se acabó el tiempo de ${Scope.label(this, prefs.researchTrigger)}.") + " Hasta la medianoche solo funcionan el navegador " +
                    "(sin YouTube, redes ni juegos) y las apps esenciales.",
                14f, Ui.TEXT,
            ).apply { setPadding(0, dp(6), 0, 0) })
            banner.addView(primaryButton("🔎 Abrir navegador para investigar") {
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://www.google.com/")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (_: Exception) {}
            })
            if (prefs.agendaEnabled) {
                banner.addView(primaryButton("📋 Mi rutina de hoy", filled = false) { showToday() })
                banner.addView(primaryButton("➕ Programar un evento", filled = false) { startActivity(Intent(this, NewEventActivity::class.java)) })
            }
            banner.addView(primaryButton("Terminar con PIN", filled = false) { startActivity(Intent(this, UsageActivity::class.java)) })
            content.addView(banner)
            // En modo investigación la pantalla de inicio solo muestra este botón.
            return
        }

        // Filtros
        val dpm = getSystemService(DevicePolicyManager::class.java)
        val adminOn = dpm.isAdminActive(ComponentName(this, AdminReceiver::class.java))
        val done = listOf(FilterVpnService.running, GuardAccessibilityService.running, adminOn, prefs.lockEnabled).count { it }
        val filters = card()
        filters.addView(cardHeader("🛡", "Filtros", done == 4))
        filters.addView(label(
            "Bloqueo de sitios para adultos, incógnito, protección contra desinstalar y PIN. $done de 4 activos.",
            14f, Ui.MUTED,
        ).apply { setPadding(0, dp(8), 0, 0) })
        filters.addView(primaryButton("Abrir filtros") { startActivity(Intent(this, FiltersActivity::class.java)) })
        content.addView(filters)

        // Uso del tiempo
        val usage = card()
        usage.addView(cardHeader("⏱", "Uso del tiempo", if (prefs.limits.isEmpty()) null else true))
        if (!Usage.hasPermission(this)) {
            usage.addView(label("Mira cuánto tiempo pasas en cada app y ponles un máximo diario.", 14f, Ui.MUTED)
                .apply { setPadding(0, dp(8), 0, 0) })
        } else {
            val data = Usage.todayUsage(this)
            val total = data.values.sum()
            usage.addView(label("Hoy: ${Usage.format(total)} en el teléfono", 15f, Ui.TEXT, bold = true)
                .apply { setPadding(0, dp(8), 0, dp(4)) })
            data.entries.sortedByDescending { it.value }.take(3).forEach { (pkg, ms) ->
                val pct = if (total > 0) ms * 100 / total else 0
                usage.addView(label("• ${Scope.label(this, pkg)}: ${Usage.format(ms)} ($pct %)", 14f, Ui.MUTED))
            }
            usage.addView(label("Límites diarios: ${prefs.limits.size} apps", 14f, Ui.MUTED).apply { setPadding(0, dp(4), 0, 0) })
        }
        usage.addView(primaryButton("Ver uso y límites") { startActivity(Intent(this, UsageActivity::class.java)) })
        content.addView(usage)

        agendaCard()

        // Rutinas saludables
        val routines = card()
        val (doneR, totalR) = Routine.progress(this)
        routines.addView(cardHeader("🌱", "Rutinas saludables", if (Routine.enabled(this)) true else null))
        routines.addView(label(
            "Días limpio: ${Routine.cleanDays(this)} · Hoy: $doneR de $totalR rutinas. Cepillarte, ejercicio en la mañana y en la noche, leer y dejar el celular fuera del cuarto, con aviso a la hora.",
            14f, Ui.MUTED,
        ).apply { setPadding(0, dp(8), 0, 0) })
        routines.addView(primaryButton("Ver mis rutinas") { startActivity(Intent(this, RoutinesActivity::class.java)) })
        content.addView(routines)

        // Lecturas
        val books = card()
        books.addView(cardHeader("📚", "Lecturas que ayudan", null))
        books.addView(label("Libros de psicología para entender la adicción y salir de ella, y canales de YouTube que sí valen la pena.",
            14f, Ui.MUTED).apply { setPadding(0, dp(8), 0, 0) })
        books.addView(primaryButton("Ver lecturas") { startActivity(Intent(this, ReadingsActivity::class.java)) })
        content.addView(books)

        // Pantalla de inicio con iconos grises
        val home = card()
        val isHome = LauncherActivity.isDefaultHome(this)
        home.addView(cardHeader("🔒", "Iconos grises", isHome))
        home.addView(label(
            "Usa Vida Saludable como pantalla de inicio: las apps bloqueadas se ven grises y transparentes, con candado. " +
                "No hace falta quitar tu cuenta de Google.",
            14f, Ui.MUTED,
        ).apply { setPadding(0, dp(8), 0, 0) })
        home.addView(primaryButton(if (isHome) "Ver mi inicio" else "Usar como pantalla de inicio", filled = !isHome) {
            if (isHome) startActivity(Intent(this, LauncherActivity::class.java)) else {
                Toast.makeText(this, "Elige \"Inicio Vida Saludable\" como app de inicio", Toast.LENGTH_LONG).show()
                LauncherActivity.openHomeSettings(this)
            }
        })
        content.addView(home)
    }

    // ---------- Agenda con alarma ----------

    private fun agendaCard() {
        val c = card()
        val on = prefs.agendaEnabled
        c.addView(cardHeader("📅", "Agenda con alarma", on))
        c.addView(label(
            "Lee los eventos de tu Google Calendar. A la hora de cada uno, el teléfono muestra el evento en toda la pantalla, " +
                "lo lee en voz alta y no te deja salir hasta marcar el check, que se habilita a los 2 minutos.",
            14f, Ui.MUTED,
        ).apply { setPadding(0, dp(8), 0, 0) })
        when {
            !Agenda.hasPermission(this) -> c.addView(primaryButton("Permitir leer el calendario") {
                requestPermissions(arrayOf(Manifest.permission.READ_CALENDAR), REQ_CAL)
            })
            !on -> c.addView(primaryButton("Activar agenda con alarma") {
                prefs.agendaEnabled = true
                GuardAccessibilityService.instance?.refreshScope()
                Thread { Agenda.scheduleNext(this) }.start()
                render()
            })
            else -> {
                if (Build.VERSION.SDK_INT >= 34 && !getSystemService(NotificationManager::class.java).canUseFullScreenIntent()) {
                    c.addView(label("Falta permitir que la alarma salga en pantalla completa.", 14f, Ui.AMBER, bold = true)
                        .apply { setPadding(0, dp(8), 0, 0) })
                    c.addView(primaryButton("Permitir pantalla completa") {
                        startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:$packageName")))
                    })
                }
                val events = Agenda.upcoming(this, days = 2, limit = 3)
                c.addView(label(if (events.isEmpty()) "No hay eventos en los próximos 2 días." else "Próximos eventos:",
                    14f, Ui.TEXT, bold = true).apply { setPadding(0, dp(10), 0, dp(2)) })
                val fmt = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                events.forEach { c.addView(label("• ${fmt.format(Date(it.begin))}  ${it.title}", 14f, Ui.MUTED)) }
                c.addView(primaryButton("📋 Ver mi rutina de hoy") { showToday() })
                c.addView(primaryButton(if (prefs.userName.isBlank()) "👋 Poner mi nombre" else "👋 Nombre: ${prefs.userName} (cambiar)", filled = false) { askName() })
                c.addView(primaryButton("➕ Programar un evento", filled = false) { startActivity(Intent(this, NewEventActivity::class.java)) })
                c.addView(android.widget.Switch(this).apply {
                    text = "Sonar cuando llega el recordatorio del calendario (no solo a la hora del evento)"
                    isChecked = prefs.alarmAtReminder
                    setOnCheckedChangeListener { _, on -> prefs.alarmAtReminder = on; Thread { Agenda.scheduleNext(this@MainActivity) }.start() }
                    setPadding(0, dp(10), 0, dp(4))
                })
                c.addView(label("Sonido: " + (prefs.alarmSoundName ?: "alarma del teléfono"), 14f, Ui.MUTED).apply { setPadding(0, dp(6), 0, 0) })
                c.addView(primaryButton("🎵 Elegir sonido o canción", filled = false) { chooseSound() })
                c.addView(primaryButton("Probar alarma (15 segundos)", filled = false) {
                    prefs.activeEvent = listOf("Prueba de Vida Saludable", "Así se verá y sonará cada evento de tu calendario.",
                        "", System.currentTimeMillis().toString()).joinToString("\u001F")
                    prefs.activeEventSince = System.currentTimeMillis()
                    startActivity(EventAlarmActivity.intent(this, test = true))
                })
                c.addView(primaryButton("Apagar agenda (pide PIN)", filled = false) { askPinThen {
                    prefs.agendaEnabled = false
                    GuardAccessibilityService.instance?.refreshScope()
                    Thread { Agenda.scheduleNext(this) }.start()
                    render()
                } })
            }
        }
        content.addView(c)
    }

    /** Pide el nombre del usuario (al abrir la app por primera vez o al tocar "Cambiar nombre"). */
    private fun askName() {
        prefs.askedName = true
        val input = EditText(this).apply {
            hint = "Tu nombre"
            setText(prefs.userName)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        }
        AlertDialog.Builder(this).setTitle("👋 ¿Cómo te llamas?")
            .setMessage("La voz de tu agenda te saludará por tu nombre antes de decirte qué toca hacer.")
            .setView(input)
            .setPositiveButton("Guardar") { _, _ -> prefs.userName = input.text.toString(); render() }
            .setNegativeButton("Ahora no", null)
            .show()
    }

    /** Rutina de hoy, sin alarma: lista de eventos; al tocar uno se abre en el calendario. */
    private fun showToday() {
        Thread {
            val events = Agenda.today(this)
            runOnUiThread {
                if (events.isEmpty()) {
                    AlertDialog.Builder(this).setTitle("📋 Rutina de hoy").setMessage("No tienes eventos hoy en tu calendario.")
                        .setPositiveButton("Cerrar", null).show()
                    return@runOnUiThread
                }
                val fmt = DateFormat.getTimeInstance(DateFormat.SHORT)
                val now = System.currentTimeMillis()
                val items = events.map {
                    val mark = when { it.end < now -> "✓"; it.begin <= now -> "▶"; else -> "○" }
                    "$mark  ${fmt.format(Date(it.begin))}–${fmt.format(Date(it.end))}  ${it.title}"
                }.toTypedArray()
                AlertDialog.Builder(this).setTitle("📋 Rutina de hoy")
                    .setItems(items) { _, i ->
                        val ev = events[i]
                        try {
                            startActivity(Intent(Intent.ACTION_VIEW,
                                android.content.ContentUris.withAppendedId(android.provider.CalendarContract.Events.CONTENT_URI, ev.id))
                                .putExtra(android.provider.CalendarContract.EXTRA_EVENT_BEGIN_TIME, ev.begin)
                                .putExtra(android.provider.CalendarContract.EXTRA_EVENT_END_TIME, ev.end))
                        } catch (_: Exception) {
                            AlertDialog.Builder(this).setTitle(ev.title)
                                .setMessage(listOf(ev.description, ev.location).filter { it.isNotBlank() }.joinToString("\n\n").ifBlank { "Sin detalles" })
                                .setPositiveButton("Cerrar", null).show()
                        }
                    }
                    .setPositiveButton("Cerrar", null).show()
            }
        }.start()
    }

    private fun chooseSound() {
        val options = arrayOf("Tonos de alarma del teléfono", "Una canción guardada en el teléfono (mp3)", "Volver a la alarma normal")
        AlertDialog.Builder(this).setTitle("Sonido de la alarma")
            .setItems(options) { _, i ->
                when (i) {
                    0 -> startActivityForResult(Intent(android.media.RingtoneManager.ACTION_RINGTONE_PICKER)
                        .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_TYPE, android.media.RingtoneManager.TYPE_ALARM)
                        .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_TITLE, "Sonido de la alarma"), REQ_TONE)
                    1 -> startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("audio/*"), REQ_SONG)
                    else -> { prefs.alarmSound = null; prefs.alarmSoundName = null; render() }
                }
            }
            .setNegativeButton("Cancelar", null).show()
    }

    @Deprecated("API de Activity")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == LauncherActivity.REQ_HOME) {
            // Si la ventana directa no lo dejó como inicio, abrir Ajustes > Pantalla de inicio.
            if (!LauncherActivity.isDefaultHome(this)) {
                Toast.makeText(this, "Elige \"Inicio Vida Saludable\" como app de inicio", Toast.LENGTH_LONG).show()
                LauncherActivity.openHomeSettingsScreen(this)
            } else {
                Prefs(this).homeSetupUntil = 0L
                Toast.makeText(this, "Listo: Vida Saludable es tu pantalla de inicio", Toast.LENGTH_SHORT).show()
            }
            recreate()
            return
        }
        if (resultCode != RESULT_OK || data == null) return
        val uri: Uri? = when (requestCode) {
            REQ_TONE -> if (Build.VERSION.SDK_INT >= 33)
                data.getParcelableExtra(android.media.RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            else @Suppress("DEPRECATION") data.getParcelableExtra<Uri>(android.media.RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            REQ_SONG -> data.data?.also {
                try { contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
            }
            else -> null
        }
        if (uri == null) return
        val name = try {
            if (requestCode == REQ_TONE) android.media.RingtoneManager.getRingtone(this, uri)?.getTitle(this)
            else contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        } catch (_: Exception) { null }
        prefs.alarmSound = uri.toString()
        prefs.alarmSoundName = name ?: "sonido elegido"
        Toast.makeText(this, "Sonido guardado", Toast.LENGTH_SHORT).show()
        render()
    }

    private fun askPinThen(action: () -> Unit) {
        if (!prefs.needsPin) { action(); return }
        val input = EditText(this).apply { inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD }
        AlertDialog.Builder(this).setTitle("Escribe tu PIN").setView(input)
            .setPositiveButton("Aceptar") { _, _ ->
                if (prefs.checkPin(input.text.toString())) action()
                else Toast.makeText(this, "PIN incorrecto", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancelar", null).show()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_CAL) render()
    }

    companion object {
        private const val REQ_CAL = 5
        private const val REQ_TONE = 6
        private const val REQ_SONG = 7
    }
}
