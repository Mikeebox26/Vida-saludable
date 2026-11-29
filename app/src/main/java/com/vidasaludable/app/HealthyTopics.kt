package com.vidasaludable.app

/** Turno del tema educativo guardado en el celular (la lista vive en el módulo core). */
fun HealthyVideos.nextTopic(prefs: Prefs): String {
    val topic = Shared.nextTopic(prefs.wantTopics, prefs.healthyIndex)
    prefs.healthyIndex = prefs.healthyIndex + 1
    return topic
}
