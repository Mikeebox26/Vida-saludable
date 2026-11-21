package com.vidasaludable.app

import android.content.Context
import java.util.Calendar
import java.util.Locale

/**
 * Consejos y recetas de alimentación para la pantalla de inicio (widgets) y para la voz.
 *
 * Usa solo el perfil guardado en el teléfono (preferencias "nutricion") y lo que le pase quien lo llama
 * (hora, temperatura, lluvia). No envía nada a internet.
 *
 * Privacidad: la pantalla de inicio la puede ver cualquiera que tome el teléfono. Con el modo discreto
 * (activado por defecto) los textos nunca nombran una enfermedad: dicen "para cuidarte" en vez de
 * "por tu diabetes".
 *
 * Uso desde el inicio:
 *   val tip = NutritionTips.now(context, tempC = 31.0, rain = false)
 *   tituloView.text = tip.emoji + "  " + tip.title
 *   textoView.text = tip.text
 *   tts.speak(tip.speech, ...)   // solo en los momentos de NutritionTips.voiceMoment(...)
 */
object NutritionTips {

    data class Tip(
        val emoji: String,
        val title: String,
        val text: String,
        /** Frase corta y natural para que la voz la lea. */
        val speech: String,
        /** Receta sugerida (puede ser null). */
        val recipe: Recipe? = null,
    )

    data class Recipe(
        val name: String,
        val emoji: String,
        val minutes: Int,
        val ingredients: List<String>,
        val steps: List<String>,
        /** Momentos del día: "desayuno", "media_manana", "almuerzo", "media_tarde", "cena". */
        val moments: Set<String>,
        /** Etiquetas: "bajo_azucar", "bajo_sal", "bajo_grasa", "suave" (gastritis), "hierro", "caliente", "fresco". */
        val tags: Set<String>,
        /** Etiquetas que la hacen poco recomendable: "purinas", "potasio", "picante". */
        val avoidIf: Set<String> = emptySet(),
    )

    /** Momentos en que la voz puede hablar (cada cuarto de día): media mañana, mediodía y media tarde. */
    val VOICE_MOMENTS = listOf(10 to 0, 12 to 30, 16 to 0)

    private const val PREFS = "nutricion"
    const val KEY_DISCREET = "modo_discreto"
    const val KEY_SHOW_HOME = "mostrar_en_inicio"

    fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun discreet(ctx: Context) = prefs(ctx).getBoolean(KEY_DISCREET, true)
    fun enabledOnHome(ctx: Context) = prefs(ctx).getBoolean(KEY_SHOW_HOME, true)
    fun hasProfile(ctx: Context) = prefs(ctx).let { it.getInt("edad", 0) > 0 && it.getInt("peso", 0) > 0 && it.getInt("estatura", 0) > 0 }

    /** Borra todo lo de alimentación guardado en el teléfono. */
    fun deleteAll(ctx: Context) {
        prefs(ctx).edit().clear().apply()
    }

    /** Momento del día según la hora. */
    fun moment(hour: Int): String = when (hour) {
        in 5..8 -> "desayuno"
        in 9..11 -> "media_manana"
        in 12..14 -> "almuerzo"
        in 15..18 -> "media_tarde"
        in 19..21 -> "cena"
        else -> "noche"
    }

    /** Litros de agua del día, ajustados por el calor. */
    fun waterLiters(ctx: Context, tempC: Double? = null): Double {
        val w = prefs(ctx).getInt("peso", 0)
        var l = if (w > 0) (w * 0.035).coerceIn(1.5, 3.5) else 2.0
        if (tempC != null) {
            if (tempC >= 28) l += 0.5
            if (tempC >= 33) l += 0.5
        }
        if (prefs(ctx).getBoolean("renal", false)) l = minOf(l, 2.0) // con riñones la cantidad la decide el médico
        return l
    }

    /**
     * El consejo de este momento.
     * @param tempC temperatura actual, si el inicio la conoce.
     * @param rain true si hay pronóstico de lluvia hoy.
     */
    fun now(ctx: Context, tempC: Double? = null, rain: Boolean? = null, cal: Calendar = Calendar.getInstance()): Tip {
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        val day = cal.get(Calendar.DAY_OF_YEAR)
        val m = moment(hour)
        val p = prefs(ctx)
        val has = { k: String -> p.getBoolean(k, false) }
        val sugar = has("diabetes") || has("prediabetes")
        val pressure = has("hipertension")
        val fat = has("colesterol") || has("higado")
        val stomach = has("gastritis")
        val disc = discreet(ctx)
        val water = String.format(Locale("es"), "%.1f", waterLiters(ctx, tempC))

        if (m == "noche") {
            val t = if (stomach) "Si vas a dormir pronto, mejor no comas más: dale 2 a 3 horas a tu estómago."
            else "Ya es hora de descansar. Si tienes hambre, algo ligero: un vaso de leche o una fruta."
            return Tip("🌙", "Hora de descansar", t, t)
        }

        val recipe = recipeFor(ctx, m, tempC, rain, day)

        // Clima primero, si aplica
        if (tempC != null && tempC >= 28 && (m == "media_manana" || m == "media_tarde")) {
            val t = "Hoy hace calor (${tempC.toInt()}°). Toma unos $water litros de agua en el día; lleva una botella contigo." +
                (recipe?.let { " Para refrescarte: ${it.name.lowercase()}." } ?: "")
            return Tip("☀️", "Hace calor: toma agua", t, "Hoy hace calor. Tómate un vaso de agua ahora; la meta de hoy son unos $water litros.", recipe)
        }
        if (rain == true && (m == "almuerzo" || m == "cena" || m == "media_tarde")) {
            val t = "Hay pronóstico de lluvia. Un plato caliente casero cae bien" +
                (recipe?.let { ": ${it.name.lowercase()}." } ?: ".") + " Aunque haga frío, sigue tomando agua."
            return Tip("🌧️", "Día de lluvia", t, "Hoy puede llover. Un plato caliente hecho en casa es buena idea. Y no te olvides del agua.", recipe)
        }

        val title: String
        val pool: List<String>
        when (m) {
            "desayuno" -> {
                title = "Buen desayuno"
                pool = buildList {
                    add("Desayuna con proteína: huevo, queso o yogur sin azúcar, más una fruta entera.")
                    add("Empieza el día con un vaso de agua antes del café.")
                    add("Arepa o pan, mejor uno solo y acompañado de huevo; deja el pan dulce para ocasiones especiales.")
                    if (sugar) add(if (disc) "Para cuidarte: evita jugos y pan dulce en la mañana; prefiere avena sin azúcar con fruta." else "Por el azúcar: evita jugos y pan dulce en la mañana; prefiere avena sin azúcar con fruta.")
                }
            }
            "media_manana" -> {
                title = "Merienda de media mañana"
                pool = buildList {
                    add("Una fruta entera y un puñado de maní o nueces te sostienen hasta el almuerzo.")
                    add("¿Hambre o aburrimiento? Toma un vaso de agua y espera 10 minutos antes de comer algo.")
                    add("Lleva la cuenta: ¿ya vas por medio litro de agua? La meta de hoy son unos $water litros.")
                    if (sugar) add(if (disc) "Acompaña la fruta con algo de proteína, como queso o yogur sin azúcar." else "Con el azúcar alta, acompaña la fruta con proteína (queso, yogur sin azúcar).")
                }
            }
            "almuerzo" -> {
                title = "Hora del almuerzo"
                pool = buildList {
                    add("Arma el plato: la mitad verduras, un cuarto proteína y un cuarto arroz, papa o yuca.")
                    add("Un solo almidón por plato: arroz o papa o plátano, no los tres.")
                    add("Come sin el celular en la mano: comes más despacio y te llenas con menos.")
                    if (pressure) add(if (disc) "Cocina sin cubos de caldo y no pongas el salero en la mesa." else "Por la presión: cocina sin cubos de caldo y sin salero en la mesa.")
                    if (fat) add(if (disc) "Hoy mejor asado, cocido o al horno, no frito." else "Por el colesterol o el hígado: asado, cocido o al horno, no frito.")
                }
            }
            "media_tarde" -> {
                title = "Merienda de la tarde"
                pool = buildList {
                    add("La tarde es la hora de los antojos: ten a mano fruta, yogur o maní en vez de paquetes.")
                    add("Si llevas mucho rato sentado, camina 5 minutos y toma agua.")
                    add("Cambia la gaseosa de la tarde por agua con limón o aromática sin azúcar.")
                    if (stomach) add(if (disc) "Evita el café de la tarde si te cae pesado." else "Por la gastritis: evita café y picante en la tarde.")
                }
            }
            else -> { // cena
                title = "Cena ligera"
                pool = buildList {
                    add("Cena ligera y temprano: proteína y verduras, poca harina.")
                    add("Deja de comer 2 a 3 horas antes de acostarte para dormir mejor.")
                    add("Una sopa de verduras o una tortilla con ensalada son buena cena.")
                }
            }
        }
        val text = pool[day % pool.size]
        val withRecipe = recipe?.let { "$text\n\nIdea: ${it.emoji} ${it.name} (${it.minutes} min)." } ?: text
        val emoji = when (m) { "desayuno" -> "🍳"; "media_manana" -> "🍎"; "almuerzo" -> "🍽️"; "media_tarde" -> "🥤"; else -> "🥣" }
        return Tip(emoji, title, withRecipe, text + (recipe?.let { " Una idea: ${it.name.lowercase()}." } ?: ""), recipe)
    }

    /**
     * La frase para la voz si ahora es uno de los 3 momentos del día (con 10 minutos de margen), o null.
     * El inicio decide cuándo llamar; esto evita que la voz hable más de 3 veces al día.
     */
    fun voiceMoment(ctx: Context, tempC: Double? = null, rain: Boolean? = null, cal: Calendar = Calendar.getInstance()): String? {
        if (!enabledOnHome(ctx)) return null
        val mins = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        if (VOICE_MOMENTS.none { (h, m) -> mins - (h * 60 + m) in 0..10 }) return null
        return now(ctx, tempC, rain, cal).speech
    }

    /** Recetas que le sirven a esta persona para este momento. */
    fun recipesFor(ctx: Context, moment: String): List<Recipe> {
        val p = prefs(ctx)
        val has = { k: String -> p.getBoolean(k, false) }
        val avoid = buildSet {
            if (has("gota")) add("purinas")
            if (has("renal")) add("potasio")
            if (has("gastritis")) add("picante")
        }
        val need = buildSet {
            if (has("diabetes") || has("prediabetes")) add("bajo_azucar")
            if (has("hipertension") || has("renal")) add("bajo_sal")
            if (has("colesterol") || has("higado")) add("bajo_grasa")
            if (has("gastritis")) add("suave")
        }
        return RECIPES.filter { moment in it.moments && it.avoidIf.none { a -> a in avoid } && it.tags.containsAll(need) }
    }

    private fun recipeFor(ctx: Context, moment: String, tempC: Double?, rain: Boolean?, day: Int): Recipe? {
        var list = recipesFor(ctx, moment)
        if (list.isEmpty()) return null
        val prefer = when {
            rain == true -> "caliente"
            tempC != null && tempC >= 28 -> "fresco"
            else -> null
        }
        if (prefer != null) list.filter { prefer in it.tags }.takeIf { it.isNotEmpty() }?.let { list = it }
        return list[day % list.size]
    }

    private val all = setOf("bajo_azucar", "bajo_sal", "bajo_grasa", "suave")

    val RECIPES = listOf(
        Recipe("Huevos pericos con arepa delgada", "🍳", 10,
            listOf("2 huevos", "1 tomate", "Cebolla larga", "1 arepa delgada (mejor de maíz integral)"),
            listOf("Sofríe tomate y cebolla picados con muy poco aceite.", "Agrega los huevos batidos y revuelve.", "Sirve con la arepa asada, sin mantequilla."),
            setOf("desayuno"), setOf("bajo_azucar", "bajo_sal", "caliente")),
        Recipe("Avena en hojuelas con banano y canela", "🥣", 8,
            listOf("4 cucharadas de avena", "1 taza de leche o agua", "½ banano", "Canela"),
            listOf("Cocina la avena en la leche 5 minutos.", "Sirve con banano en rodajas y canela. Sin azúcar."),
            setOf("desayuno", "cena"), all + "caliente", setOf("potasio")),
        Recipe("Yogur natural con fruta y maní", "🍓", 3,
            listOf("1 vaso de yogur natural sin azúcar", "Fresas o papaya", "1 cucharada de maní sin sal"),
            listOf("Mezcla todo en un vaso. Listo."),
            setOf("desayuno", "media_manana", "media_tarde"), setOf("bajo_azucar", "bajo_sal", "fresco")),
        Recipe("Fruta picada con limón", "🍉", 5,
            listOf("Patilla, piña o mango", "Limón"),
            listOf("Pica la fruta y exprime un poco de limón encima. Sin sal ni azúcar."),
            setOf("media_manana", "media_tarde"), setOf("bajo_sal", "bajo_grasa", "fresco")),
        Recipe("Pepino y zanahoria con queso campesino", "🥒", 5,
            listOf("1 pepino", "1 zanahoria", "1 tajada de queso campesino"),
            listOf("Corta en palitos y acompaña con el queso."),
            setOf("media_manana", "media_tarde"), all + "fresco"),
        Recipe("Limonada con hierbabuena sin azúcar", "🍋", 3,
            listOf("Agua fría", "Limón", "Hierbabuena"),
            listOf("Exprime el limón en el agua, agrega hojas de hierbabuena y hielo."),
            setOf("media_manana", "media_tarde"), all + "fresco"),
        Recipe("Pollo a la plancha con ensalada y arroz", "🍗", 25,
            listOf("1 pechuga", "Lechuga, tomate y pepino", "½ taza de arroz (mejor integral)", "Limón, ajo y hierbas"),
            listOf("Adoba el pollo con limón, ajo y hierbas (sin cubos de caldo).", "Ásalo en sartén con muy poco aceite.", "Sirve: mitad ensalada, un cuarto pollo, un cuarto arroz."),
            setOf("almuerzo", "cena"), all),
        Recipe("Lentejas con verduras", "🫘", 35,
            listOf("1 taza de lentejas", "Zanahoria, tomate, cebolla y ajo", "Comino"),
            listOf("Cocina las lentejas con agua 20 minutos.", "Agrega el guiso de verduras y comino. Poca sal.", "Sirve con ensalada; si comes arroz, que sea poquito."),
            setOf("almuerzo"), setOf("bajo_azucar", "bajo_sal", "bajo_grasa", "hierro", "caliente"), setOf("potasio", "purinas")),
        Recipe("Sopa de verduras con pollo", "🍲", 40,
            listOf("1 presa de pollo sin piel", "Zanahoria, ahuyama, habichuela, apio", "1 papa pequeña", "Cilantro"),
            listOf("Cocina el pollo en agua con cebolla y ajo.", "Agrega las verduras picadas y la papa; 20 minutos.", "Termina con cilantro. Sin cubos de caldo."),
            setOf("almuerzo", "cena"), all + "caliente"),
        Recipe("Pescado al horno con verduras", "🐟", 30,
            listOf("1 filete de tilapia o trucha", "Calabacín, pimentón y cebolla", "Limón y ajo"),
            listOf("Pon el pescado y las verduras en una bandeja.", "Limón, ajo y una cucharadita de aceite.", "Horno o sartén tapada 20 minutos."),
            setOf("almuerzo", "cena"), all, setOf("purinas")),
        Recipe("Ensalada fría de atún", "🥗", 10,
            listOf("1 lata de atún en agua", "Lechuga, tomate, cebolla morada", "½ aguacate", "Limón"),
            listOf("Escurre el atún.", "Mezcla con las verduras y el aguacate.", "Aliña con limón."),
            setOf("almuerzo", "cena"), setOf("bajo_azucar", "bajo_grasa", "fresco"), setOf("potasio")),
        Recipe("Tortilla de espinaca", "🥬", 12,
            listOf("2 huevos", "1 taza de espinaca", "Cebolla"),
            listOf("Saltea la cebolla y la espinaca.", "Agrega los huevos batidos y cocina a fuego bajo por ambos lados."),
            setOf("cena", "desayuno"), setOf("bajo_azucar", "bajo_sal", "hierro", "caliente"), setOf("potasio")),
        Recipe("Crema de ahuyama", "🎃", 30,
            listOf("½ ahuyama", "1 cebolla", "Ajo", "1 taza de leche descremada"),
            listOf("Cocina la ahuyama con cebolla y ajo.", "Licúa con la leche.", "Calienta y sirve con un poco de queso."),
            setOf("cena", "almuerzo"), all + "caliente", setOf("potasio")),
    )
}
