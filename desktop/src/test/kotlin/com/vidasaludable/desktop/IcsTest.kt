package com.vidasaludable.desktop

import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals

class IcsTest {

    private val ics = """
        BEGIN:VCALENDAR
        BEGIN:VEVENT
        UID:gym
        SUMMARY:Ejercicio\, en casa
        DTSTART;TZID=America/Bogota:20261102T060000
        DTEND;TZID=America/Bogota:20261102T070000
        RRULE:FREQ=WEEKLY;BYDAY=MO,WE,FR
        EXDATE;TZID=America/Bogota:20261202T060000
        END:VEVENT
        BEGIN:VEVENT
        UID:gym
        RECURRENCE-ID;TZID=America/Bogota:20261204T060000
        SUMMARY:Ejercicio movido
        DTSTART;TZID=America/Bogota:20261204T080000
        DTEND;TZID=America/Bogota:20261204T090000
        END:VEVENT
        BEGIN:VEVENT
        UID:libre
        SUMMARY:Todo el día
        DTSTART;VALUE=DATE:20261201
        END:VEVENT
        BEGIN:VEVENT
        UID:cita
        SUMMARY:Estudiar
        DTSTART:20261201T150000Z
        DTEND:20261201T160000Z
        END:VEVENT
        END:VCALENDAR
    """.trimIndent().replace("\n", "\r\n")

    @Test
    fun repeticionesExcepcionesYCambios() {
        val from = Instant.parse("2026-11-30T00:00:00Z")
        val to = Instant.parse("2026-12-06T00:00:00Z")
        val list = Ics.events(ics, from, to).map { it.title to it.begin.toString() }
        assertEquals(
            listOf(
                "Ejercicio, en casa" to "2026-11-30T11:00:00Z",
                "Estudiar" to "2026-12-01T15:00:00Z",
                "Ejercicio movido" to "2026-12-04T13:00:00Z",
            ),
            list,
        )
    }
}
