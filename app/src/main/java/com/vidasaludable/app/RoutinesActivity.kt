package com.vidasaludable.app

import android.app.Activity
import android.app.AlertDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.CountDownTimer
import android.text.InputType
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import com.vidasaludable.app.Routine.routineVoice
import com.vidasaludable.app.Ui.card
import com.vidasaludable.app.Ui.dp
import com.vidasaludable.app.Ui.label
import com.vidasaludable.app.Ui.primaryButton

/** Rutinas saludables del día, días limpio y botón de emergencia para los momentos de ganas. */
class RoutinesActivity : Activity() {

    private lateinit var content: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        window.statusBarColor = Color.parseColor(Ui.GREEN_DARK)
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(32))
        }
        setContentView(ScrollView(this).apply { setBackgroundColor(Color.parseColor(Ui.BG)); addView(content) })
        Routine.schedule(this)
    }

    override fun onResume() { super.onResume(); render() }

    private fun render() {
        content.removeAllViews()
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.gradient(dp(24).toFloat())
            setPadding(dp(20), dp(22), dp(20), dp(20))
        }
        val days = Routine.cleanDays(this)
        head.addView(label("🌱  Rutinas saludables", 24f, "#FFFFFF", bold = true))
        head.addView(label("Días limpio: $days" + (if (Routine.bestDays(this) > days) "   ·   Mejor racha: ${Routine.bestDays(this)}" else ""),
            18f, "#FFFFFF", bold = true).apply { setPadding(0, dp(8), 0, 0) })
        val (done, total) = Routine.progress(this)
        head.addView(label("Hoy: $done de $total rutinas hechas · ${Routine.streak(this)} días seguidos cumpliendo", 14f, "#E0F2F1")
            .apply { setPadding(0, dp(4), 0, 0) })
        content.addView(head)

        // Emergencia
        val sos = card().apply { background = Ui.rounded(Ui.AMBER_BG, dp(20).toFloat(), "#FFCC80", dp(1)) }
        sos.addView(label("🆘  ¿Tienes ganas de recaer?", 17f, Ui.AMBER, bold = true))
        sos.addView(label("Las ganas suben como una ola y bajan solas en 10 a 20 minutos. No tienes que hacer nada con ellas, solo esperar a que pasen haciendo otra cosa.",
            14f, Ui.TEXT).apply { setPadding(0, dp(6), 0, 0) })
        sos.addView(primaryButton("Tengo ganas ahora: ayúdame") { urge() })
        content.addView(sos)

        // Lista del día
        val list = card()
        list.addView(label("Hoy", 17f, Ui.TEXT, bold = true))
        val items = Routine.items(this)
        for (r in items) list.addView(row(r, items))
        list.addView(primaryButton("➕ Agregar una rutina", filled = false) { edit(null, items) })
        content.addView(list)

        // Ajustes
        val cfg = card()
        cfg.addView(Switch(this).apply {
            text = "Avisarme a la hora de cada rutina"
            isChecked = Routine.enabled(this@RoutinesActivity)
            setOnCheckedChangeListener { _, v -> Routine.setEnabled(this@RoutinesActivity, v) }
        })
        cfg.addView(Switch(this).apply {
            text = "Decirla en voz alta (no habla en silencio ni en llamada)"
            isChecked = routineVoice
            setOnCheckedChangeListener { _, v -> routineVoice = v }
            setPadding(0, dp(10), 0, 0)
        })
        cfg.addView(primaryButton("Volver a las rutinas de fábrica", filled = false) {
            AlertDialog.Builder(this).setMessage("Se borrarán tus cambios a las rutinas. ¿Seguro?")
                .setPositiveButton("Sí") { _, _ -> Routine.resetDefaults(this); render() }
                .setNegativeButton("No", null).show()
        })
        cfg.addView(primaryButton("Recaí: empezar a contar de nuevo", filled = false) {
            AlertDialog.Builder(this).setTitle("Empezar de nuevo")
                .setMessage("Recaer no borra lo que avanzaste: tu mejor racha queda guardada. Piensa qué pasó justo antes (hora, lugar, emoción) y agrega una rutina para ese momento.")
                .setPositiveButton("Empezar de nuevo") { _, _ -> Routine.relapse(this); render() }
                .setNegativeButton("Cancelar", null).show()
        })
        cfg.addView(primaryButton("📚 Lecturas que ayudan", filled = false) { startActivity(Intent(this, ReadingsActivity::class.java)) })
        content.addView(cfg)
    }

    private fun row(r: Routine.Item, all: List<Routine.Item>): LinearLayout {
        val done = Routine.isDone(this, r.id)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, dp(10))
            alpha = if (r.enabled) 1f else 0.45f
        }
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { edit(r, all) }
        }
        texts.addView(label("${r.time}   ${r.emoji} ${r.title}", 15f, Ui.TEXT, bold = true))
        texts.addView(label(r.detail, 13f, Ui.MUTED))
        box.addView(texts)
        box.addView(TextView(this).apply {
            text = if (done) "✓" else "○"
            textSize = 22f
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor(if (done) Ui.GREEN else "#90A4AE"))
            layoutParams = LinearLayout.LayoutParams(dp(52), dp(52))
            setOnClickListener {
                if (!done) { Routine.markDone(this@RoutinesActivity, r.id); Toast.makeText(this@RoutinesActivity, "¡Bien hecho! 💪", Toast.LENGTH_SHORT).show(); render() }
            }
        })
        return box
    }

    /** Editar o crear una rutina: nombre, detalle, hora y si está activa. */
    private fun edit(r: Routine.Item?, all: List<Routine.Item>) {
        val form = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0) }
        val title = EditText(this).apply { hint = "Nombre (ej. Orar, Llamar a mamá)"; setText(r?.title ?: ""); inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES }
        val detail = EditText(this).apply { hint = "Qué hacer exactamente"; setText(r?.detail ?: "") }
        var hour = r?.hour ?: 8
        var minute = r?.minute ?: 0
        val timeBtn = primaryButton(String.format(java.util.Locale.US, "🕒 %d:%02d", hour, minute), filled = false) {}
        timeBtn.setOnClickListener {
            TimePickerDialog(this, { _, h, m -> hour = h; minute = m; timeBtn.text = String.format(java.util.Locale.US, "🕒 %d:%02d", h, m) },
                hour, minute, true).show()
        }
        val active = Switch(this).apply { text = "Activa"; isChecked = r?.enabled ?: true; setPadding(0, dp(10), 0, 0) }
        form.addView(title); form.addView(detail); form.addView(timeBtn); form.addView(active)
        val dlg = AlertDialog.Builder(this).setTitle(if (r == null) "Nueva rutina" else "Editar rutina").setView(form)
            .setPositiveButton("Guardar") { _, _ ->
                val t = title.text.toString().trim()
                if (t.isEmpty()) return@setPositiveButton
                val item = Routine.Item(r?.id ?: ("propia_" + System.currentTimeMillis()), r?.emoji ?: "✅", t,
                    detail.text.toString().trim(), hour, minute, active.isChecked)
                Routine.save(this, all.filter { it.id != item.id } + item)
                render()
            }
            .setNegativeButton("Cancelar", null)
        if (r != null) dlg.setNeutralButton("Borrar") { _, _ -> Routine.save(this, all.filter { it.id != r.id }); render() }
        dlg.show()
    }

    /** Plan de emergencia: 10 minutos guiados para que la ola de ganas pase. */
    private fun urge() {
        val steps = listOf(
            "1. Suelta el celular ahora y ponte de pie.",
            "2. Lávate la cara con agua fría.",
            "3. Haz 20 sentadillas o 10 flexiones.",
            "4. Respira: 4 segundos tomando aire, 6 soltándolo, 10 veces.",
            "5. Sal del cuarto: ve a donde haya otras personas.",
            "6. Escríbele o llama a alguien de confianza.",
            "7. Recuerda por qué empezaste: " + BlockedActivity.QUOTES.random(),
        )
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(22), dp(10), dp(22), 0) }
        val clock = label("10:00", 34f, Ui.GREEN, bold = true).apply { gravity = Gravity.CENTER }
        body.addView(clock)
        body.addView(label(steps.joinToString("\n"), 15f, Ui.TEXT).apply { setPadding(0, dp(10), 0, 0) })
        val timer = object : CountDownTimer(10 * 60_000L, 1000L) {
            override fun onTick(ms: Long) { val s = ms / 1000; clock.text = String.format(java.util.Locale.US, "%d:%02d", s / 60, s % 60) }
            override fun onFinish() { clock.text = "¡Lo lograste! 🌱" }
        }.start()
        AlertDialog.Builder(this).setTitle("🆘 La ola pasa").setView(body)
            .setPositiveButton("Ya pasó") { _, _ -> timer.cancel(); Toast.makeText(this, "Cada vez que resistes, el hábito se debilita 💪", Toast.LENGTH_LONG).show() }
            .setNeutralButton("Llamar a alguien") { _, _ ->
                timer.cancel()
                try { startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:"))) } catch (_: Exception) {}
            }
            .setOnCancelListener { timer.cancel() }
            .show()
    }
}
