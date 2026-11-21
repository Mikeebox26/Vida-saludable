package com.vidasaludable.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Toast
import com.vidasaludable.app.Ui.card
import com.vidasaludable.app.Ui.dp
import com.vidasaludable.app.Ui.label
import com.vidasaludable.app.Ui.primaryButton

/** Uso de cada app hoy (tiempo y porcentaje) y límites diarios. */
class UsageActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var content: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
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
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        content.removeAllViews()
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.gradient(dp(24).toFloat())
            setPadding(dp(20), dp(24), dp(20), dp(22))
        }
        head.addView(label("⏱  Uso del tiempo", 26f, "#FFFFFF", bold = true))
        head.addView(label(
            "Pon un máximo diario a cada app. Si una se pasa, el teléfono entra en modo investigación hasta medianoche.",
            15f, "#E0F2F1",
        ).apply { setPadding(0, dp(6), 0, 0) })
        content.addView(head)

        if (!Usage.hasPermission(this)) {
            val c = card()
            c.addView(label("Falta un permiso", 17f, Ui.TEXT, bold = true))
            c.addView(label(
                "Para medir el tiempo, Android pide \"Acceso a datos de uso\". Busca Vida Saludable en la lista y actívalo.",
                14f, Ui.MUTED,
            ).apply { setPadding(0, dp(8), 0, 0) })
            c.addView(primaryButton("Dar acceso a datos de uso") {
                try {
                    startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:$packageName")))
                } catch (_: Exception) {
                    startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                }
            })
            content.addView(c)
            return
        }
        if (!GuardAccessibilityService.running) {
            content.addView(card().apply {
                background = Ui.rounded(Ui.AMBER_BG, dp(20).toFloat())
                addView(label("Para que los límites bloqueen apps, activa el guardián en Filtros.", 14f, Ui.AMBER, bold = true))
            })
        }

        researchCard()

        val data = Usage.todayUsage(this)
        val limits = prefs.limits
        val total = data.values.sum()
        val pkgs = (data.keys + limits.keys).distinct().sortedByDescending { data[it] ?: 0L }
        val browsers = Scope.browsers(this)

        val list = card()
        list.addView(label("Hoy: ${Usage.format(total)}", 18f, Ui.TEXT, bold = true))
        list.addView(label("Toca una app para ponerle o cambiarle el límite.", 13f, Ui.MUTED).apply { setPadding(0, dp(2), 0, dp(6)) })
        for (pkg in pkgs) {
            val ms = data[pkg] ?: 0L
            val pct = if (total > 0) (ms * 100 / total).toInt() else 0
            val limit = limits[pkg]
            val over = limit != null && ms >= limit * 60_000L
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dp(10), 0, dp(10))
                isClickable = true
                setOnClickListener { askLimit(pkg, pkg in browsers) }
            }
            val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            top.addView(label(Scope.label(this, pkg), 15f, Ui.TEXT, bold = true).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            top.addView(label("${Usage.format(ms)} · $pct %", 14f, Ui.MUTED))
            row.addView(top)
            row.addView(ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 100
                progress = if (limit != null) (ms * 100 / (limit * 60_000L)).toInt().coerceAtMost(100) else pct
                progressTintList = ColorStateList.valueOf(Color.parseColor(if (over) Ui.AMBER else Ui.GREEN))
                progressBackgroundTintList = ColorStateList.valueOf(Color.parseColor("#DCE8DF"))
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(6)).apply { topMargin = dp(6) }
            })
            val limitText = when {
                limit == null -> "Sin límite"
                over -> "Límite: ${Usage.format(limit * 60_000L)} · agotado"
                else -> "Límite: ${Usage.format(limit * 60_000L)} · quedan ${Usage.format(limit * 60_000L - ms)}"
            }
            row.addView(label(limitText, 13f, if (over) Ui.AMBER else Ui.MUTED).apply { setPadding(0, dp(4), 0, 0) })
            list.addView(row)
        }
        if (pkgs.isEmpty()) list.addView(label("Todavía no hay datos de hoy.", 14f, Ui.MUTED))
        content.addView(list)
    }

    private fun researchCard() {
        val c = card()
        val active = Usage.isResearchMode(prefs)
        c.addView(label(if (active) "📚  Modo investigación activo" else "📚  Modo investigación", 17f,
            if (active) Ui.AMBER else Ui.TEXT, bold = true))
        val allowed = when (prefs.exceptionsMode) {
            0 -> "el navegador, llamadas, mensajes de texto (SMS), bancos y mapas. WhatsApp y redes sociales quedan bloqueados"
            1 -> "el navegador, llamadas y bancos"
            else -> "solo el navegador"
        }
        c.addView(label(
            "Cuando se activa siguen funcionando $allowed. En el navegador no abren YouTube, redes sociales ni juegos.",
            14f, Ui.MUTED,
        ).apply { setPadding(0, dp(6), 0, 0) })
        c.addView(primaryButton("Cambiar qué sigue funcionando", filled = false) {
            withPin {
                val opts = arrayOf("Llamadas, SMS, bancos y mapas", "Solo llamadas y bancos", "Solo el navegador")
                AlertDialog.Builder(this).setTitle("Durante el modo investigación")
                    .setSingleChoiceItems(opts, prefs.exceptionsMode) { d, which ->
                        prefs.exceptionsMode = which; d.dismiss(); render()
                    }.show()
            }
        })
        if (!active) c.addView(primaryButton("Activar modo investigación ahora") {
            AlertDialog.Builder(this)
                .setMessage("Hasta medianoche solo funcionarán el navegador para estudiar y las apps esenciales. Para terminarlo antes necesitarás tu PIN. ¿Empezamos?")
                .setPositiveButton("Sí, empezar") { _, _ ->
                    Usage.startResearchMode(prefs, packageName)
                    prefs.researchEndedDay = ""
                    GuardAccessibilityService.instance?.onResearchStarted() ?: FilterVpnService.reset(this)
                    Thread { Owner.sync(this) }.start()
                    render()
                }
                .setNegativeButton("No", null).show()
        })
        if (active) c.addView(primaryButton("Terminar modo investigación (PIN)", filled = false) {
            withPin {
                prefs.researchDay = ""
                prefs.researchEndedDay = Usage.today()
                GuardAccessibilityService.instance?.onResearchEnded()
                FilterVpnService.reset(this)
                Thread { Owner.sync(this) }.start()
                render()
            }
        })
        content.addView(c)
    }

    private fun askLimit(pkg: String, isBrowser: Boolean) {
        val name = Scope.label(this, pkg)
        val current = prefs.limits[pkg]
        val choices = listOf(15, 30, 45, 60, 90, 120, 180)
        val labels = (choices.map { Usage.format(it * 60_000L) } + "Otro…" + "Sin límite").toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Tiempo máximo al día en $name" + if (isBrowser) "\n(el navegador nunca se bloquea del todo)" else "")
            .setItems(labels) { _, which ->
                when {
                    which < choices.size -> setLimit(pkg, choices[which], current)
                    which == choices.size -> askCustom(pkg, current)
                    else -> setLimit(pkg, null, current)
                }
            }.show()
    }

    private fun askCustom(pkg: String, current: Int?) {
        val input = EditText(this).apply { inputType = InputType.TYPE_CLASS_NUMBER; hint = "minutos" }
        AlertDialog.Builder(this).setTitle("Minutos al día").setView(input)
            .setPositiveButton("Guardar") { _, _ -> input.text.toString().toIntOrNull()?.let { setLimit(pkg, it, current) } }
            .setNegativeButton("Cancelar", null).show()
    }

    /** Bajar un límite es libre; subirlo o quitarlo pide el PIN. */
    private fun setLimit(pkg: String, minutes: Int?, current: Int?) {
        val apply = {
            val m = prefs.limits.toMutableMap()
            if (minutes == null || minutes <= 0) m.remove(pkg) else m[pkg] = minutes
            prefs.limits = m
            GuardAccessibilityService.instance?.refreshScope()
            render()
        }
        val loosening = current != null && (minutes == null || minutes > current)
        if (loosening) withPin(apply) else apply()
    }

    private fun withPin(action: () -> Unit) {
        if (!prefs.needsPin) { action(); return }
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        }
        AlertDialog.Builder(this).setTitle("Escribe tu PIN").setView(input)
            .setPositiveButton("Aceptar") { _, _ ->
                if (prefs.checkPin(input.text.toString())) action()
                else Toast.makeText(this, "PIN incorrecto", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancelar", null).show()
    }
}
