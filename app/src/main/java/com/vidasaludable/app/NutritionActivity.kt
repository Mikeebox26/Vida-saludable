package com.vidasaludable.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Toast
import com.vidasaludable.app.Ui.card
import com.vidasaludable.app.Ui.cardHeader
import com.vidasaludable.app.Ui.dp
import com.vidasaludable.app.Ui.label
import com.vidasaludable.app.Ui.primaryButton
import java.util.Locale

/**
 * Consejos de alimentación según edad, peso, estatura y enfermedades propias o de la familia.
 * Basado en guías públicas (OMS, OPS, ADA, AHA/DASH, Guías Alimentarias de Colombia).
 * Los datos se guardan solo en el teléfono. No reemplaza a un médico ni a un nutricionista.
 */
class NutritionActivity : Activity() {

    private lateinit var content: LinearLayout
    private val sp by lazy { getSharedPreferences("nutricion", Context.MODE_PRIVATE) }
    private val prefs by lazy { Prefs(this) }

    /** Los datos personales solo se ven tras el PIN y se vuelven a ocultar al salir de la pantalla. */
    private var unlocked = false

    private val ownConditions = linkedMapOf(
        "diabetes" to "Diabetes",
        "prediabetes" to "Prediabetes o azúcar alta",
        "hipertension" to "Hipertensión (presión alta)",
        "colesterol" to "Colesterol o triglicéridos altos",
        "renal" to "Enfermedad de los riñones",
        "gota" to "Ácido úrico alto o gota",
        "gastritis" to "Gastritis o reflujo",
        "higado" to "Hígado graso",
        "anemia" to "Anemia",
    )
    private val familyConditions = linkedMapOf(
        "f_diabetes" to "Diabetes",
        "f_hipertension" to "Hipertensión",
        "f_corazon" to "Infarto o enfermedad del corazón",
        "f_colesterol" to "Colesterol alto",
        "f_cancer_colon" to "Cáncer de colon",
        "f_obesidad" to "Obesidad",
    )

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
        render()
    }

    override fun onPause() {
        super.onPause()
        if (unlocked) { unlocked = false; render() }
    }

    private fun render() {
        content.removeAllViews()
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.gradient(dp(24).toFloat())
            setPadding(dp(20), dp(24), dp(20), dp(22))
        }
        head.addView(label("🥗  Alimentación", 26f, "#FFFFFF", bold = true))
        head.addView(label("Consejos según tu edad, tu peso y tu salud. Tus datos se quedan solo en este teléfono.", 15f, "#E0F2F1")
            .apply { setPadding(0, dp(6), 0, 0) })
        content.addView(head)

        if (hasProfile() && !unlocked) {
            lockedView()
            disclaimer()
            return
        }

        // Datos
        val form = card()
        form.addView(cardHeader("1", "Tus datos", if (hasProfile()) true else null))
        val name = EditText(this).apply {
            hint = "Tu nombre (opcional, para hablarte por tu nombre)"
            setText(sp.getString("nombre", ""))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
            background = Ui.rounded(Ui.BG, dp(12).toFloat(), "#DCE8DF", dp(1))
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(10) }
        }
        form.addView(name)
        val age = number("Edad (años)", sp.getInt("edad", 0))
        val weight = number("Peso (kg)", sp.getInt("peso", 0))
        val height = number("Estatura (cm)", sp.getInt("estatura", 0))
        form.addView(age); form.addView(weight); form.addView(height)
        val sex = RadioGroup(this).apply {
            orientation = RadioGroup.HORIZONTAL
            setPadding(0, dp(8), 0, 0)
        }
        val male = RadioButton(this).apply { text = "Hombre"; id = 1001 }
        val female = RadioButton(this).apply { text = "Mujer"; id = 1002 }
        sex.addView(male); sex.addView(female)
        when (sp.getString("sexo", "")) { "h" -> male.isChecked = true; "m" -> female.isChecked = true }
        form.addView(sex)

        form.addView(label("Lo que tienes tú", 15f, Ui.TEXT, bold = true).apply { setPadding(0, dp(14), 0, dp(2)) })
        val own = ownConditions.map { (k, v) -> k to check(v, k) }
        own.forEach { form.addView(it.second) }
        form.addView(label("Lo que hay en tu familia (padres, hermanos, abuelos)", 15f, Ui.TEXT, bold = true).apply { setPadding(0, dp(14), 0, dp(2)) })
        val fam = familyConditions.map { (k, v) -> k to check(v, k) }
        fam.forEach { form.addView(it.second) }

        form.addView(primaryButton("Guardar y ocultar mis datos") {
            val a = age.text.toString().toIntOrNull() ?: 0
            val w = weight.text.toString().toIntOrNull() ?: 0
            val h = height.text.toString().toIntOrNull() ?: 0
            if (a !in 5..110 || w !in 15..350 || h !in 80..250) {
                Toast.makeText(this, "Revisa edad, peso (kg) y estatura (cm)", Toast.LENGTH_LONG).show()
                return@primaryButton
            }
            sp.edit().apply {
                putInt("edad", a); putInt("peso", w); putInt("estatura", h)
                putString("sexo", if (male.isChecked) "h" else if (female.isChecked) "m" else "")
                putString("nombre", name.text.toString().trim().take(30))
                (own + fam).forEach { (k, cb) -> putBoolean(k, cb.isChecked) }
            }.apply()
            Routine.schedule(this)
            unlocked = false
            Toast.makeText(this, "Guardado. Tus datos quedan ocultos.", Toast.LENGTH_SHORT).show()
            render()
        })
        content.addView(form)

        if (hasProfile()) showAdvice()
        privacyCard()
        disclaimer()
    }

    /** Lo que ve cualquiera que abra esta pantalla: nada personal. */
    private fun lockedView() {
        val c = card()
        c.addView(cardHeader("🔒", "Tus datos están guardados y ocultos", null))
        c.addView(label(
            "Tu edad, peso, enfermedades y recomendaciones personales no se muestran aquí para que nadie más las vea al abrir la app. " +
                "Los consejos del inicio y la voz ya los usan.", 14f, Ui.TEXT).apply { setPadding(0, dp(8), 0, 0) })
        if (!prefs.hasPin) c.addView(label("Crea un PIN en Filtros para que solo tú puedas verlos.", 13f, Ui.MUTED).apply { setPadding(0, dp(6), 0, 0) })
        c.addView(primaryButton(if (prefs.hasPin) "Ver o editar mis datos (pide PIN)" else "Ver o editar mis datos") {
            withPin { unlocked = true; render() }
        })
        content.addView(c)

        val r = card()
        r.addView(cardHeader("🙆", "Rutina saludable cada 3 horas", null))
        r.addView(label("A las 8, 11, 14, 17 y 20 h te llega un aviso corto: pausa activa, caminar, agua o descansar los ojos.", 14f, Ui.TEXT)
            .apply { setPadding(0, dp(8), 0, 0) })
        r.addView(CheckBox(this).apply {
            text = "Recibir la rutina cada 3 horas"
            isChecked = Routine.enabled(this@NutritionActivity)
            setOnCheckedChangeListener { _, v -> Routine.setEnabled(this@NutritionActivity, v) }
        })
        content.addView(r)

        generalSection()
    }

    private fun withPin(action: () -> Unit) {
        if (!prefs.hasPin) { action(); return }
        val input = EditText(this).apply { inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD }
        AlertDialog.Builder(this).setTitle("Escribe tu PIN").setView(input)
            .setPositiveButton("Aceptar") { _, _ ->
                if (prefs.checkPin(input.text.toString())) action()
                else Toast.makeText(this, "PIN incorrecto", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancelar", null).show()
    }

    private fun generalSection() {
        section("🍽️", "Para todos los días", listOf(
            "Arma el plato así: la mitad verduras, un cuarto proteína (huevo, pollo, pescado, frijol, lenteja) y un cuarto almidón (arroz, papa, yuca, arepa) mejor integral.",
            "Al menos 5 porciones de frutas y verduras al día (unos 400 g).",
            "Azúcar añadida: menos de 25 g al día (unas 6 cucharaditas). Una gaseosa de 400 ml ya trae unos 40 g.",
            "Sal: menos de 5 g al día (una cucharadita), contando la de embutidos, caldos en cubo, salsas y paquetes.",
            "Prefiere agua; deja gaseosas, jugos de caja y bebidas energizantes para ocasiones especiales.",
            "Menos ultraprocesados: paquetes, salchichas, galletas, comida rápida. Más comida hecha en casa.",
        ))
    }

    private fun disclaimer() {
        content.addView(label(
            "⚠️ Estos consejos son orientación general basada en guías de la OMS, OPS, la Asociación Americana de Diabetes, " +
                "la dieta DASH y las Guías Alimentarias de Colombia. No reemplazan a tu médico ni a un nutricionista: si tienes una " +
                "enfermedad o tomas medicamentos, consulta antes de cambiar tu alimentación.",
            12f, Ui.MUTED,
        ).apply { setPadding(dp(4), dp(16), dp(4), 0) })
    }

    private fun privacyCard() {
        val c = card()
        c.addView(cardHeader("🔒", "Tu privacidad", null))
        c.addView(label(
            "Tus datos de salud se guardan solo en este teléfono: no se suben a internet, no van a la copia de seguridad de Google " +
                "y ninguna otra app puede leerlos.", 14f, Ui.TEXT).apply { setPadding(0, dp(8), 0, 0) })
        val home = CheckBox(this).apply {
            text = "Mostrar consejos y recetas en la pantalla de inicio y con la voz"
            isChecked = NutritionTips.enabledOnHome(this@NutritionActivity)
            setOnCheckedChangeListener { _, v -> sp.edit().putBoolean(NutritionTips.KEY_SHOW_HOME, v).apply() }
        }
        val discreet = CheckBox(this).apply {
            text = "Modo discreto: en el inicio y en la voz nunca se nombran tus enfermedades"
            isChecked = NutritionTips.discreet(this@NutritionActivity)
            setOnCheckedChangeListener { _, v -> sp.edit().putBoolean(NutritionTips.KEY_DISCREET, v).apply() }
        }
        val routine = CheckBox(this).apply {
            text = "Rutina saludable cada 3 horas (pausa activa, agua, caminar)"
            isChecked = Routine.enabled(this@NutritionActivity)
            setOnCheckedChangeListener { _, v -> Routine.setEnabled(this@NutritionActivity, v) }
        }
        c.addView(home); c.addView(discreet); c.addView(routine)
        var armed = false
        c.addView(primaryButton("Borrar mis datos de alimentación") {
            if (!armed) {
                armed = true
                Toast.makeText(this, "Toca otra vez para borrar todo", Toast.LENGTH_SHORT).show()
                return@primaryButton
            }
            NutritionTips.deleteAll(this)
            Toast.makeText(this, "Datos borrados", Toast.LENGTH_SHORT).show()
            render()
        })
        content.addView(c)
    }

    private fun hasProfile() = sp.getInt("edad", 0) > 0 && sp.getInt("peso", 0) > 0 && sp.getInt("estatura", 0) > 0

    private fun number(hint: String, value: Int) = EditText(this).apply {
        this.hint = hint
        if (value > 0) setText(value.toString())
        inputType = InputType.TYPE_CLASS_NUMBER
        background = Ui.rounded(Ui.BG, dp(12).toFloat(), "#DCE8DF", dp(1))
        setPadding(dp(12), dp(10), dp(12), dp(10))
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = dp(10) }
    }

    private fun check(text: String, key: String) = CheckBox(this).apply {
        this.text = text
        isChecked = sp.getBoolean(key, false)
    }

    private fun has(k: String) = sp.getBoolean(k, false)

    private fun section(icon: String, title: String, tips: List<String>) {
        if (tips.isEmpty()) return
        val c = card()
        c.addView(label("$icon  $title", 17f, Ui.TEXT, bold = true))
        tips.forEach { c.addView(label("• $it", 14f, Ui.TEXT).apply { setPadding(0, dp(8), 0, 0) }) }
        content.addView(c)
    }

    private fun showAdvice() {
        val age = sp.getInt("edad", 0)
        val w = sp.getInt("peso", 0).toDouble()
        val hM = sp.getInt("estatura", 0) / 100.0
        val male = sp.getString("sexo", "") == "h"
        val female = sp.getString("sexo", "") == "m"
        val bmi = w / (hM * hM)
        val adult = age >= 18

        // Resumen
        val (cat, catTip) = when {
            !adult -> "—" to "En menores de 18 años el IMC se mide con tablas por edad: pide a un médico que revise tu curva de crecimiento."
            bmi < 18.5 -> "Bajo peso" to "Sube de peso con comida de verdad: más porciones de frijol, lenteja, huevo, leche, aguacate y frutos secos."
            bmi < 25 -> "Peso saludable" to "Mantén tu peso: platos equilibrados y actividad física la mayoría de los días."
            bmi < 30 -> "Sobrepeso" to "Bajar un 5–10 % de tu peso ya mejora el azúcar y la presión. Hazlo despacio: 0,5 a 1 kg por semana."
            else -> "Obesidad" to "Bajar un 5–10 % de tu peso ya trae beneficios grandes. Vale la pena hacerlo con un médico o nutricionista."
        }
        val idealLow = 18.5 * hM * hM
        val idealHigh = 24.9 * hM * hM
        val water = (w * 0.035).coerceIn(1.5, 3.5)
        val summary = card()
        summary.addView(cardHeader("2", "Tu resumen", null))
        if (adult) {
            summary.addView(label(String.format(Locale("es"), "IMC: %.1f · %s", bmi, cat), 20f, Ui.GREEN, bold = true).apply { setPadding(0, dp(10), 0, 0) })
            summary.addView(label(String.format(Locale("es"), "Peso saludable para tu estatura: %.0f a %.0f kg", idealLow, idealHigh), 14f, Ui.MUTED))
        }
        summary.addView(label(catTip, 14f, Ui.TEXT).apply { setPadding(0, dp(8), 0, 0) })
        summary.addView(label(String.format(Locale("es"), "💧 Agua: unos %.1f litros al día (más si haces ejercicio o hace calor).", water), 14f, Ui.TEXT)
            .apply { setPadding(0, dp(8), 0, 0) })
        content.addView(summary)

        generalSection()

        // Enfermedades propias
        val sugar = has("diabetes") || has("prediabetes")
        section("🩸", "Azúcar en la sangre", if (!sugar) emptyList() else listOf(
            "Reparte los carbohidratos en 3 comidas y 1–2 meriendas; no te saltes comidas, sobre todo si usas insulina o pastillas.",
            "Un solo almidón por comida: no juntes arroz + papa + arepa + plátano en el mismo plato.",
            "Fruta entera en vez de jugo; acompáñala con algo de proteína (queso, yogur sin azúcar, maní).",
            "Elimina gaseosas, jugos con azúcar, panela en exceso, postres y pan blanco diario.",
            "Camina 10–15 minutos después de comer: ayuda a bajar el azúcar.",
            "Fibra todos los días: avena, frijol, lenteja, verduras.",
        ) + if (has("prediabetes")) listOf("Con prediabetes, bajar un 5–7 % de peso y 150 minutos de ejercicio a la semana reduce mucho el riesgo de llegar a diabetes.") else emptyList())

        section("❤️", "Presión arterial", if (!has("hipertension")) emptyList() else listOf(
            "Sigue la dieta DASH: muchas frutas, verduras, granos integrales y lácteos bajos en grasa.",
            "Sal: menos de 5 g al día. Cocina sin cubos de caldo, no pongas el salero en la mesa, revisa el sodio de las etiquetas.",
            "Evita embutidos (salchicha, jamón, mortadela), enlatados, paquetes y salsas de bolsa.",
            "Come alimentos con potasio: banano, aguacate, espinaca, frijoles (si no tienes problema en los riñones).",
            "Reduce alcohol y café en exceso; no fumes.",
        ))

        section("🫀", "Colesterol y triglicéridos", if (!has("colesterol")) emptyList() else listOf(
            "Menos fritos, piel del pollo, chicharrón, mantequilla y embutidos.",
            "Usa aceite de oliva o canola en poca cantidad; come aguacate y nueces.",
            "Pescado 2 veces por semana (sardina, atún, trucha).",
            "Avena y legumbres a diario: su fibra ayuda a bajar el colesterol.",
            "Los triglicéridos suben con azúcar, harinas blancas y alcohol: redúcelos.",
        ))

        section("🫘", "Riñones", if (!has("renal")) emptyList() else listOf(
            "Habla con tu nefrólogo antes de cambiar tu dieta: la cantidad de proteína, potasio, fósforo y agua depende de tu etapa.",
            "Muy poca sal y nada de ultraprocesados.",
            "No uses sustitutos de sal con potasio sin consultar.",
            "Evita analgésicos como ibuprofeno sin orden médica.",
        ))

        section("🦶", "Ácido úrico y gota", if (!has("gota")) emptyList() else listOf(
            "Limita vísceras (hígado, riñón), mariscos y carnes rojas.",
            "Evita cerveza y bebidas o jugos con mucha fructosa.",
            "Toma suficiente agua todos los días.",
            "Los lácteos bajos en grasa y las cerezas pueden ayudar.",
        ))

        section("🔥", "Gastritis y reflujo", if (!has("gastritis")) emptyList() else listOf(
            "Comidas pequeñas y frecuentes; no te acuestes antes de 2–3 horas de comer.",
            "Reduce picante, fritos, café, alcohol, chocolate y gaseosas si te dan síntomas.",
            "Come despacio y a horas fijas.",
        ))

        section("🧪", "Hígado graso", if (!has("higado")) emptyList() else listOf(
            "Lo más importante es bajar de peso poco a poco y hacer ejercicio.",
            "Cero gaseosas y jugos azucarados; muy poco alcohol o nada.",
            "Menos harinas blancas y fritos.",
        ))

        section("🩸", "Anemia", if (!has("anemia")) emptyList() else listOf(
            "Hierro: carnes rojas magras, hígado (si no tienes gota), frijol, lenteja, espinaca.",
            "Acompaña el hierro con vitamina C (naranja, guayaba, limón) para absorberlo mejor.",
            "No tomes café o té justo con las comidas principales.",
        ))

        // Familia (prevención)
        val prevention = mutableListOf<String>()
        if (has("f_diabetes") && !sugar) prevention += "Diabetes en la familia: hazte un examen de glucosa en ayunas cada año y mantén la cintura bajo control (hombres < 94 cm, mujeres < 80 cm)."
        if (has("f_hipertension") && !has("hipertension")) prevention += "Hipertensión en la familia: mide tu presión al menos una vez al año y cuida la sal desde ya."
        if (has("f_corazon")) prevention += "Enfermedad del corazón en la familia: no fumes, haz 150 minutos de ejercicio a la semana y revisa colesterol y presión cada año."
        if (has("f_colesterol") && !has("colesterol")) prevention += "Colesterol alto en la familia: pide un perfil de lípidos y prefiere grasas buenas (aguacate, aceite de oliva, pescado)."
        if (has("f_cancer_colon")) prevention += "Cáncer de colon en la familia: mucha fibra, menos carnes procesadas y pregunta al médico cuándo hacerte la colonoscopia (suele ser antes de los 45)."
        if (has("f_obesidad") && bmi < 25) prevention += "Obesidad en la familia: mantén tus hábitos; evita bebidas azucaradas y la comida rápida frecuente."
        section("👨‍👩‍👧", "Por tu familia (prevención)", prevention)

        // Edad
        val byAge = mutableListOf<String>()
        when {
            age < 18 -> byAge += "Estás creciendo: no hagas dietas estrictas sin un profesional. Desayuna siempre y toma leche o yogur."
            age >= 50 -> {
                byAge += "Desde los 50: más calcio y vitamina D (lácteos, sardinas, sol de la mañana) para cuidar los huesos."
                byAge += "Proteína en cada comida para no perder músculo; el cuerpo absorbe menos vitamina B12, pregunta al médico si necesitas suplemento."
            }
            age >= 40 -> byAge += "Desde los 40: hazte cada año glucosa, colesterol y presión arterial."
        }
        if (female && age in 15..50) byAge += "Si puedes quedar embarazada, el ácido fólico (verduras verdes, legumbres) es importante."
        if (male && age >= 40) byAge += "Los hombres tienen más riesgo del corazón desde los 40: cuida la cintura y la presión."
        section("🎂", "Según tu edad", byAge)
    }
}
