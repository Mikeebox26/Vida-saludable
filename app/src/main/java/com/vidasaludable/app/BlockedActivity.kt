package com.vidasaludable.app

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/** Pantalla que aparece cuando algo se bloquea. */
class BlockedActivity : Activity() {

    private val messages = listOf(
        "Cada vez que eliges no entrar, tu cerebro se hace más fuerte.",
        "Respira profundo. Las ganas pasan en unos minutos.",
        "Sal a caminar, toma agua o llama a alguien. Tú decides tu día.",
        "No es fuerza de voluntad sola: es construir un entorno que te cuida.",
        "Recuerda por qué empezaste.",
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val reason = intent.getStringExtra(EXTRA_REASON) ?: "Contenido bloqueado."
        val pad = (24 * resources.displayMetrics.density).toInt()
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(pad, pad, pad, pad)
            setBackgroundColor(Color.parseColor("#1B5E20"))
        }
        layout.addView(TextView(this).apply {
            text = "🛡️"
            textSize = 64f
            gravity = Gravity.CENTER
        })
        layout.addView(TextView(this).apply {
            text = reason
            textSize = 22f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, pad, 0, pad / 2)
        })
        layout.addView(TextView(this).apply {
            text = messages.random()
            textSize = 17f
            setTextColor(Color.parseColor("#E8F5E9"))
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, pad)
        })
        layout.addView(Button(this).apply {
            text = "Volver al inicio"
            setOnClickListener {
                startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                finish()
            }
        })
        setContentView(layout)
    }

    companion object {
        const val EXTRA_REASON = "reason"
    }
}
