package com.vidasaludable.app

import android.Manifest
import android.app.Activity
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.provider.CalendarContract
import android.text.InputType
import android.view.Gravity
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.Toast
import com.vidasaludable.app.Ui.card
import com.vidasaludable.app.Ui.dp
import com.vidasaludable.app.Ui.label
import com.vidasaludable.app.Ui.primaryButton
import java.text.DateFormat
import java.util.Calendar
import java.util.TimeZone

/** Crear un evento en tu Google Calendar desde la app (se sincroniza solo con tu cuenta). */
class NewEventActivity : Activity() {

    private lateinit var content: LinearLayout
    private val start: Calendar = Calendar.getInstance().apply {
        add(Calendar.HOUR_OF_DAY, 1); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }

    private class Cal(val id: Long, val name: String) { override fun toString() = name }

    private val durations = listOf(15, 30, 45, 60, 90, 120, 180)
    private val repeats = listOf("No se repite" to null, "Todos los días" to "FREQ=DAILY",
        "Lunes a viernes" to "FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR", "Cada semana" to "FREQ=WEEKLY")
    private val reminders = listOf("A la hora del evento" to 0, "5 minutos antes" to 5, "10 minutos antes" to 10,
        "15 minutos antes" to 15, "30 minutos antes" to 30)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        window.statusBarColor = Color.parseColor(Ui.GREEN_DARK)
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(32))
        }
        setContentView(ScrollView(this).apply {
            setBackgroundColor(Color.parseColor(Ui.BG))
            addView(content)
        })
        if (checkSelfPermission(Manifest.permission.WRITE_CALENDAR) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.WRITE_CALENDAR, Manifest.permission.READ_CALENDAR), REQ)
        }
        render()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        render()
    }

    private fun canWrite() = checkSelfPermission(Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED

    private fun calendars(): List<Cal> {
        val out = mutableListOf<Pair<Cal, Int>>()
        try {
            contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                arrayOf(CalendarContract.Calendars._ID, CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
                    CalendarContract.Calendars.ACCOUNT_TYPE, CalendarContract.Calendars.IS_PRIMARY),
                "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ? AND ${CalendarContract.Calendars.VISIBLE} = 1",
                arrayOf(CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR.toString()), null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val google = c.getString(2) == "com.google"
                    val primary = c.getInt(3) == 1
                    val score = (if (google) 2 else 0) + (if (primary) 1 else 0)
                    out += Cal(c.getLong(0), c.getString(1) ?: "Calendario") to score
                }
            }
        } catch (_: Exception) {}
        return out.sortedByDescending { it.second }.map { it.first }
    }

    private fun render() {
        content.removeAllViews()
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.gradient(dp(24).toFloat())
            setPadding(dp(20), dp(24), dp(20), dp(22))
        }
        head.addView(label("➕  Programar evento", 26f, "#FFFFFF", bold = true))
        head.addView(label("Se guarda en tu Google Calendar y la alarma de Vida Saludable lo hará cumplir.", 15f, "#E0F2F1")
            .apply { setPadding(0, dp(6), 0, 0) })
        content.addView(head)

        if (!canWrite()) {
            val c = card()
            c.addView(label("Falta permitir que la app escriba en tu calendario.", 15f, Ui.TEXT))
            c.addView(primaryButton("Permitir") {
                requestPermissions(arrayOf(Manifest.permission.WRITE_CALENDAR, Manifest.permission.READ_CALENDAR), REQ)
            })
            content.addView(c)
            return
        }
        val cals = calendars()
        if (cals.isEmpty()) {
            content.addView(card().apply { addView(label("No encontré un calendario donde guardar. Abre Google Calendar una vez y vuelve.", 15f, Ui.TEXT)) })
            return
        }

        val form = card()
        val title = EditText(this).apply {
            hint = "¿Qué vas a hacer? (ej. Estudiar inglés)"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            background = Ui.rounded(Ui.BG, dp(12).toFloat(), "#DCE8DF", dp(1))
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        form.addView(title)

        val dateFmt = DateFormat.getDateInstance(DateFormat.FULL)
        val timeFmt = DateFormat.getTimeInstance(DateFormat.SHORT)
        lateinit var whenBtn: android.widget.Button
        lateinit var timeBtn: android.widget.Button
        whenBtn = primaryButton("📅 " + dateFmt.format(start.time), filled = false) {
            DatePickerDialog(this, { _, y, m, d ->
                start.set(y, m, d); whenBtn.text = "📅 " + dateFmt.format(start.time)
            }, start.get(Calendar.YEAR), start.get(Calendar.MONTH), start.get(Calendar.DAY_OF_MONTH)).show()
        }
        timeBtn = primaryButton("⏰ " + timeFmt.format(start.time), filled = false) {
            TimePickerDialog(this, { _, h, min ->
                start.set(Calendar.HOUR_OF_DAY, h); start.set(Calendar.MINUTE, min); timeBtn.text = "⏰ " + timeFmt.format(start.time)
            }, start.get(Calendar.HOUR_OF_DAY), start.get(Calendar.MINUTE), false).show()
        }
        form.addView(whenBtn)
        form.addView(timeBtn)

        form.addView(label("Duración", 14f, Ui.MUTED).apply { setPadding(0, dp(12), 0, 0) })
        val dur = spinner(durations.map { if (it < 60) "$it minutos" else if (it % 60 == 0) "${it / 60} h" else "${it / 60} h ${it % 60} min" }, 3)
        form.addView(dur)
        form.addView(label("Repetir", 14f, Ui.MUTED).apply { setPadding(0, dp(10), 0, 0) })
        val rep = spinner(repeats.map { it.first }, 0)
        form.addView(rep)
        form.addView(label("Aviso", 14f, Ui.MUTED).apply { setPadding(0, dp(10), 0, 0) })
        val rem = spinner(reminders.map { it.first }, 2)
        form.addView(rem)
        form.addView(label("Calendario", 14f, Ui.MUTED).apply { setPadding(0, dp(10), 0, 0) })
        val cal = Spinner(this).apply { adapter = ArrayAdapter(this@NewEventActivity, android.R.layout.simple_spinner_dropdown_item, cals) }
        form.addView(cal)
        val notes = EditText(this).apply {
            hint = "Notas (opcional): se leen en voz alta en la alarma"
            minLines = 2
            gravity = Gravity.TOP
            background = Ui.rounded(Ui.BG, dp(12).toFloat(), "#DCE8DF", dp(1))
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(12) }
        }
        form.addView(notes)

        form.addView(primaryButton("Guardar en mi calendario") {
            val t = title.text.toString().trim()
            if (t.isEmpty()) { Toast.makeText(this, "Escribe qué vas a hacer", Toast.LENGTH_SHORT).show(); return@primaryButton }
            val minutes = durations[dur.selectedItemPosition]
            val rule = repeats[rep.selectedItemPosition].second
            val begin = start.timeInMillis
            val v = ContentValues().apply {
                put(CalendarContract.Events.CALENDAR_ID, (cal.selectedItem as Cal).id)
                put(CalendarContract.Events.TITLE, t)
                put(CalendarContract.Events.DESCRIPTION, notes.text.toString().trim())
                put(CalendarContract.Events.DTSTART, begin)
                put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
                if (rule == null) put(CalendarContract.Events.DTEND, begin + minutes * 60_000L)
                else { put(CalendarContract.Events.RRULE, rule); put(CalendarContract.Events.DURATION, "PT${minutes}M") }
                put(CalendarContract.Events.HAS_ALARM, 1)
            }
            try {
                val uri = contentResolver.insert(CalendarContract.Events.CONTENT_URI, v) ?: throw IllegalStateException()
                val id = uri.lastPathSegment!!.toLong()
                val before = reminders[rem.selectedItemPosition].second
                contentResolver.insert(CalendarContract.Reminders.CONTENT_URI, ContentValues().apply {
                    put(CalendarContract.Reminders.EVENT_ID, id)
                    put(CalendarContract.Reminders.MINUTES, before)
                    put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT)
                })
                Thread { try { Agenda.scheduleNext(this) } catch (_: Exception) {} }.start()
                Toast.makeText(this, "✅ Guardado: $t", Toast.LENGTH_LONG).show()
                finish()
            } catch (_: Exception) {
                Toast.makeText(this, "No se pudo guardar el evento", Toast.LENGTH_LONG).show()
            }
        })
        content.addView(form)
    }

    private fun spinner(items: List<String>, selected: Int) = Spinner(this).apply {
        adapter = ArrayAdapter(this@NewEventActivity, android.R.layout.simple_spinner_dropdown_item, items)
        setSelection(selected)
    }

    companion object { private const val REQ = 11 }
}
