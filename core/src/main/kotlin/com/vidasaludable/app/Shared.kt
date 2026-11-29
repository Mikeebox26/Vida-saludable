package com.vidasaludable.app

import java.security.MessageDigest

/**
 * Reglas que valen igual en el celular y en el computador. Si cambias algo aquí, cambia en las dos apps.
 */
object Shared {

    /** Frases de éxito que cambian en la pantalla gris (celular y computador). */
    val QUOTES = listOf(
        "La disciplina es elegir entre lo que quieres ahora y lo que más quieres.",
        "El éxito es la suma de pequeños esfuerzos repetidos día tras día.",
        "No cuentes los días, haz que los días cuenten.",
        "Lo que haces hoy puede mejorar todos tus mañanas.",
        "Tu futuro se construye con lo que haces hoy, no mañana.",
        "La motivación te pone en marcha; el hábito te mantiene en el camino.",
        "Cada vez que dices no a una distracción, le dices sí a tus sueños.",
        "No esperes el momento perfecto: toma el momento y hazlo perfecto.",
        "Quien domina su atención, domina su vida.",
        "Los grandes logros nacen de decisiones pequeñas y constantes.",
        "Hoy cuesta, mañana se agradece.",
        "El dolor de la disciplina pesa gramos; el del arrepentimiento, toneladas.",
        "Sé más fuerte que tu excusa más fuerte.",
        "La constancia vence lo que la dicha no alcanza.",
        "Enfócate en avanzar, no en ser perfecto.",
        "Tu tiempo es tu vida: no lo regales al scroll.",
        "Haz hoy lo que otros no quieren y vivirás mañana como otros no pueden.",
        "Un hombre libre es dueño de sus impulsos.",
        "Pequeños pasos todos los días llevan a lugares enormes.",
        "Las ganas pasan; el orgullo de haberlo logrado se queda.",
        "Invierte en ti: es la única inversión que siempre da ganancias.",
        "El éxito no es suerte: es lo que haces cuando nadie te ve.",
        "Elige el progreso sobre el placer de un momento.",
        "Cierra esta puerta y abre la de tus metas.",
    )

    /** El check de un evento de la agenda se habilita tras 2 minutos. */
    const val EVENT_WAIT_MS = 2 * 60 * 1000L

    /** La voz recuerda el evento cada 3 minutos. */
    const val REMIND_MS = 3 * 60_000L

    const val DEFAULT_KEYWORDS = "porn,porno,xxx,hentai,nsfw,desnuda,desnudas,nudes,onlyfans,xvideos,xnxx,pornhub"

    /** Huella del PIN (nunca se guarda el PIN en claro). */
    fun pinHash(pin: String): String {
        val d = MessageDigest.getInstance("SHA-256").digest(("vs-salt:" + pin).toByteArray())
        return d.joinToString("") { "%02x".format(it) }
    }

    /** Siguiente tema educativo a buscar, por turnos. */
    fun nextTopic(own: Set<String>, index: Int): String {
        val list = own.sorted().ifEmpty { HealthyVideos.TOPICS }
        return list[Math.floorMod(index, list.size)]
    }
}
