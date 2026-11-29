package com.vidasaludable.app

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/** Pantalla gris que tapa una app bloqueada, con una frase distinta cada vez para seguir adelante. */
class BlockedActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        window.statusBarColor = Color.parseColor("#212121")
        val reason = intent.getStringExtra(EXTRA_REASON) ?: "Contenido bloqueado."
        val app = intent.getStringExtra(EXTRA_APP)
        val pad = (28 * resources.displayMetrics.density).toInt()
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(pad, pad, pad, pad)
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.parseColor("#616161"), Color.parseColor("#212121")),
            )
        }
        layout.addView(TextView(this).apply {
            text = "🔒"
            textSize = 56f
            gravity = Gravity.CENTER
        })
        if (app != null) layout.addView(TextView(this).apply {
            text = "$app está bloqueada"
            textSize = 15f
            setTextColor(Color.parseColor("#BDBDBD"))
            gravity = Gravity.CENTER
            setPadding(0, pad / 2, 0, 0)
        })
        val quote = TextView(this).apply {
            textSize = 24f
            setTypeface(Typeface.SERIF, Typeface.BOLD_ITALIC)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setLineSpacing(0f, 1.2f)
            setPadding(0, pad, 0, pad / 2)
        }
        layout.addView(quote)
        layout.addView(TextView(this).apply {
            text = reason
            textSize = 15f
            setTextColor(Color.parseColor("#E0E0E0"))
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, pad)
        })
        layout.addView(Button(this).apply {
            text = "Volver al inicio"
            isAllCaps = false
            setOnClickListener { goHome() }
        })
        setContentView(layout)

        var i = QUOTES.indices.random()
        val rotate = object : Runnable {
            override fun run() {
                quote.text = "“${QUOTES[i % QUOTES.size]}”"
                i++
                handler.postDelayed(this, 8000)
            }
        }
        rotate.run()
    }

    private fun goHome() {
        startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    @Deprecated("API de Activity")
    override fun onBackPressed() = goHome()

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    companion object {
        const val EXTRA_REASON = "reason"
        const val EXTRA_APP = "app"

        /** Frases compartidas con la versión de computador (módulo core, Shared.kt). */
        val QUOTES = Shared.QUOTES
    }
}
