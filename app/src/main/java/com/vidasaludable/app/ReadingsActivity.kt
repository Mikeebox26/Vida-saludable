package com.vidasaludable.app

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import com.vidasaludable.app.Ui.card
import com.vidasaludable.app.Ui.dp
import com.vidasaludable.app.Ui.label
import com.vidasaludable.app.Ui.primaryButton

/**
 * Lecturas para entender la adicción y salir de ella, y canales de YouTube que sí valen la pena.
 * Los enlaces son páginas reales de editoriales y librerías (revisadas el 24-11-2026).
 */
class ReadingsActivity : Activity() {

    class Book(val emoji: String, val title: String, val author: String, val why: String, val url: String)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        window.statusBarColor = Color.parseColor(Ui.GREEN_DARK)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(32))
        }
        setContentView(ScrollView(this).apply { setBackgroundColor(Color.parseColor(Ui.BG)); addView(content) })

        val head = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.gradient(dp(24).toFloat())
            setPadding(dp(20), dp(22), dp(20), dp(20))
        }
        head.addView(label("📚  Lecturas que ayudan", 24f, "#FFFFFF", bold = true))
        head.addView(label("Entender cómo funciona la adicción le quita fuerza. Lee 15 minutos al día, mejor de noche y sin el celular cerca.",
            14f, "#E0F2F1").apply { setPadding(0, dp(6), 0, 0) })
        content.addView(head)

        content.addView(label("Para entender y vencer la adicción", 17f, Ui.TEXT, bold = true).apply { setPadding(dp(4), dp(18), 0, 0) })
        BOOKS.forEach { content.addView(bookCard(it)) }

        content.addView(label("En YouTube, solo lo que te hace crecer", 17f, Ui.TEXT, bold = true).apply { setPadding(dp(4), dp(18), 0, 0) })
        val yt = card()
        yt.addView(label("Busca y ve estos canales: lo que ves es lo que YouTube aprende a mostrarte.", 14f, Ui.MUTED))
        for ((name, what) in HealthyVideos.CHANNELS) {
            yt.addView(primaryButton("▶  $name · $what", filled = false) {
                open("https://www.youtube.com/results?search_query=" + Uri.encode(name))
            })
        }
        content.addView(yt)
    }

    private fun bookCard(b: Book) = card().apply {
        addView(label("${b.emoji}  ${b.title}", 16f, Ui.TEXT, bold = true))
        addView(label(b.author, 13f, Ui.MUTED).apply { setPadding(0, dp(2), 0, 0) })
        addView(label(b.why, 14f, Ui.TEXT).apply { setPadding(0, dp(8), 0, 0) })
        addView(primaryButton("Ver el libro", filled = false) { open(b.url) })
    }

    private fun open(url: String) {
        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        catch (_: Exception) { Toast.makeText(this, "No hay un navegador para abrir el enlace", Toast.LENGTH_SHORT).show() }
    }

    companion object {
        val BOOKS = listOf(
            Book("🧠", "Generación dopamina", "Anna Lembke, psiquiatra de la Universidad de Stanford",
                "Explica por qué el placer fácil (pantallas, pornografía) deja al cerebro con más ganas y menos alegría, y cómo recuperar el equilibrio con un ayuno de dopamina.",
                "https://www.casadellibro.com.co/libro-generacion-dopamina/9788419130334/16553212"),
            Book("🔬", "Your Brain on Porn (en inglés)", "Gary Wilson",
                "El libro más conocido sobre cómo la pornografía de internet cambia el cerebro y cómo lo recuperan quienes la dejan. Esta página de The Reward Foundation lo resume gratis.",
                "https://rewardfoundation.org/your-brain-on-porn/"),
            Book("⚛️", "Hábitos atómicos", "James Clear",
                "Cómo cambiar un hábito con pasos pequeños: hacer difícil lo malo (como esta app) y fácil lo bueno.",
                "https://www.planetadelibros.com/libro-habitos-atomicos/310441"),
            Book("🔁", "El poder de los hábitos", "Charles Duhigg",
                "Señal, rutina y recompensa: para dejar un hábito hay que reconocer qué lo dispara y cambiar la rutina.",
                "https://www.casadellibro.com.co/libro-el-poder-de-los-habitos/9788417664138/9072337"),
            Book("🌅", "Cómo hacer que te pasen cosas buenas", "Marian Rojas Estapé, psiquiatra",
                "Cortisol, dopamina y emociones explicados fácil, con ideas prácticas para vivir con calma.",
                "https://www.planetadelibros.com/libro-como-hacer-que-te-pasen-cosas-buenas/273631"),
            Book("📵", "Minimalismo digital", "Cal Newport",
                "Un plan de 30 días para usar el celular a tu favor y volver a las cosas que importan.",
                "https://www.planetadelibros.com/libro-minimalismo-digital/312831"),
            Book("🎰", "Irresistible", "Adam Alter",
                "Cómo las apps y las redes están diseñadas para engancharnos, y cómo defenderse.",
                "https://www.planetadelibros.com/libro-irresistible/262243"),
            Book("🕯️", "El hombre en busca de sentido", "Viktor Frankl",
                "Un clásico de la psicología: quien tiene un porqué para vivir puede vencer casi cualquier cómo.",
                "https://www.casadellibro.com.co/libro-el-hombre-en-busca-de-sentido/9788425432026/2742385"),
        )
    }
}
