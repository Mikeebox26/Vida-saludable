package com.vidasaludable.app

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/** Vista gris con candado y frases de éxito que cambian. La usan la capa del guardián y la pantalla de bloqueo. */
object BlockedView {

    /** La pantalla queda bloqueada este tiempo antes de mostrar los botones. */
    const val SHOW_MS = 3_000L

    fun create(context: Context, reason: String, app: String?, onBrowser: (() -> Unit)? = null, onHome: () -> Unit): View {
        val d = context.resources.displayMetrics.density
        val pad = (28 * d).toInt()
        val layout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(pad, pad, pad, pad)
            isClickable = true // se traga los toques: nada pasa a la app de abajo
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.parseColor("#616161"), Color.parseColor("#212121")),
            )
        }
        layout.addView(TextView(context).apply { text = "🔒"; textSize = 56f; gravity = Gravity.CENTER })
        if (app != null) layout.addView(TextView(context).apply {
            text = "$app está bloqueada"
            textSize = 15f
            setTextColor(Color.parseColor("#BDBDBD"))
            gravity = Gravity.CENTER
            setPadding(0, pad / 2, 0, 0)
        })
        val quote = TextView(context).apply {
            textSize = 24f
            setTypeface(Typeface.SERIF, Typeface.BOLD_ITALIC)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setLineSpacing(0f, 1.2f)
            setPadding(0, pad, 0, pad / 2)
        }
        layout.addView(quote)
        layout.addView(TextView(context).apply {
            text = reason
            textSize = 15f
            setTextColor(Color.parseColor("#E0E0E0"))
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, pad)
        })
        val wait = TextView(context).apply {
            textSize = 14f
            setTextColor(Color.parseColor("#BDBDBD"))
            gravity = Gravity.CENTER
        }
        layout.addView(wait)
        val buttons = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            visibility = View.INVISIBLE
        }
        buttons.addView(Button(context).apply {
            text = "Volver al inicio"
            isAllCaps = false
            setOnClickListener { onHome() }
        })
        if (onBrowser != null) buttons.addView(Button(context).apply {
            text = "🔎 Abrir el navegador"
            isAllCaps = false
            setOnClickListener { onBrowser() }
        })
        layout.addView(buttons)
        val handler = Handler(Looper.getMainLooper())
        // Bloqueado 3 segundos: luego aparecen los botones.
        val start = System.currentTimeMillis()
        val countdown = object : Runnable {
            override fun run() {
                val left = SHOW_MS - (System.currentTimeMillis() - start)
                if (left <= 0) { wait.visibility = View.GONE; buttons.visibility = View.VISIBLE; return }
                wait.text = "Espera ${(left + 999) / 1000} s…"
                handler.postDelayed(this, 250)
            }
        }
        countdown.run()
        var i = BlockedActivity.QUOTES.indices.random()
        val rotate = object : Runnable {
            override fun run() {
                if (!layout.isAttachedToWindow && i > 0 && quote.text.isNotEmpty()) return
                quote.text = "“${BlockedActivity.QUOTES[i % BlockedActivity.QUOTES.size]}”"
                i++
                handler.postDelayed(this, 8000)
            }
        }
        rotate.run()
        return layout
    }
}
