package com.vidasaludable.app

/**
 * YouTube sano: no se puede cambiar el algoritmo de YouTube por dentro, pero sí lo que se busca y se ve,
 * que es lo que más le enseña qué mostrar. Aquí están los temas y canales educativos que la app busca
 * cuando el usuario no escribió los suyos, y cuando se cierra un Short.
 *
 * Los canales se abren como búsqueda en YouTube (no con un enlace fijo), así siempre funcionan aunque el
 * canal cambie su dirección.
 */
object HealthyVideos {

    /** Temas que se buscan por turnos si el usuario no tiene temas propios. */
    val TOPICS = listOf(
        "hábitos saludables", "cómo superar una adicción", "ejercicio en casa sin equipo", "ciencia explicada",
        "finanzas personales para principiantes", "aprender inglés desde cero", "historia universal documental",
        "programación para principiantes", "recetas saludables fáciles", "meditación guiada en español",
        "psicología de la motivación", "dopamina y adicciones explicado", "cómo estudiar mejor", "rutina de estiramientos",
    )

    /** Canales educativos en español (se abren como búsqueda en YouTube). */
    val CHANNELS = listOf(
        "Khan Academy Español" to "Matemáticas, ciencias y más, gratis",
        "CuriosaMente" to "Ciencia y preguntas curiosas en videos cortos",
        "Quantum Fracture" to "Física explicada con dibujos",
        "CdeCiencia" to "Ciencia y experimentos",
        "Date un Vlog" to "Física y astronomía para todos",
        "La Hiperactina" to "Biología y medicina",
        "Derivando" to "Matemáticas divertidas",
        "julioprofe" to "Clases de matemáticas paso a paso",
        "Kurzgesagt En Pocas Palabras" to "Ciencia animada",
        "TED en Español" to "Charlas que inspiran",
        "Aprendemos Juntos 2030" to "Entrevistas de vida y psicología",
    )

    fun nextTopic(prefs: Prefs): String {
        val list = prefs.wantTopics.sorted().ifEmpty { TOPICS }
        val i = prefs.healthyIndex
        prefs.healthyIndex = i + 1
        return list[Math.floorMod(i, list.size)]
    }
}
