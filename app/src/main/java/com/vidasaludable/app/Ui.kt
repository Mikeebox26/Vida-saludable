package com.vidasaludable.app

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/** Colores y piezas de interfaz compartidas (sin librerías externas). */
object Ui {
    const val GREEN = "#2E7D32"
    const val GREEN_DARK = "#1B5E20"
    const val TEAL = "#00695C"
    const val MINT = "#E8F5E9"
    const val BG = "#F3F7F4"
    const val TEXT = "#1F2D27"
    const val MUTED = "#5F6F67"
    const val AMBER = "#EF6C00"
    const val AMBER_BG = "#FFF3E0"

    fun Activity.dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    fun rounded(color: String, radius: Float, stroke: String? = null, strokePx: Int = 0) =
        GradientDrawable().apply {
            setColor(Color.parseColor(color))
            cornerRadius = radius
            if (stroke != null) setStroke(strokePx, Color.parseColor(stroke))
        }

    fun gradient(radius: Float) = GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        intArrayOf(Color.parseColor("#43A047"), Color.parseColor(TEAL)),
    ).apply { cornerRadius = radius }

    fun Activity.label(s: String, size: Float, color: String, bold: Boolean = false) = TextView(this).apply {
        text = s
        textSize = size
        setTextColor(Color.parseColor(color))
        if (bold) setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL), Typeface.BOLD)
        setLineSpacing(0f, 1.15f)
    }

    fun Activity.pill(on: Boolean): TextView = TextView(this).apply {
        text = if (on) "● Activo" else "● Pendiente"
        textSize = 12f
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(Color.parseColor(if (on) GREEN else AMBER))
        background = rounded(if (on) MINT else AMBER_BG, dp(20).toFloat())
        setPadding(dp(10), dp(4), dp(10), dp(4))
    }

    fun Activity.primaryButton(s: String, filled: Boolean = true, onClick: () -> Unit) = Button(this).apply {
        text = s
        isAllCaps = false
        textSize = 15f
        stateListAnimator = null
        setTextColor(Color.parseColor(if (filled) "#FFFFFF" else GREEN))
        val shape = if (filled) rounded(GREEN, dp(14).toFloat())
        else rounded("#FFFFFF", dp(14).toFloat(), GREEN, dp(1))
        background = RippleDrawable(ColorStateList.valueOf(Color.parseColor("#3366BB6A")), shape, null)
        setPadding(dp(16), dp(12), dp(16), dp(12))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(10) }
        setOnClickListener { onClick() }
    }

    fun Activity.card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded("#FFFFFF", dp(20).toFloat(), "#DCE8DF", dp(1))
        elevation = dp(2).toFloat()
        setPadding(dp(18), dp(18), dp(18), dp(18))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(14) }
    }

    /** Fila de título de una tarjeta: número en círculo, título y estado. */
    fun Activity.cardHeader(number: String, title: String, on: Boolean?): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(TextView(this@cardHeader).apply {
                text = number
                textSize = 15f
                gravity = Gravity.CENTER
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(Color.WHITE)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor(if (on == true) GREEN else "#90A4AE"))
                }
                layoutParams = LinearLayout.LayoutParams(dp(30), dp(30)).apply { rightMargin = dp(12) }
            })
            addView(label(title, 17f, TEXT, bold = true).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            if (on != null) addView(pill(on))
        }

    fun Activity.spacer(h: Int) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(h))
    }
}
