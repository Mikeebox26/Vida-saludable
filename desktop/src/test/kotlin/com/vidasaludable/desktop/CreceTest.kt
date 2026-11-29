package com.vidasaludable.desktop

import kotlin.test.Test
import kotlin.test.assertEquals

class CreceTest {
    private fun vr(id: String, title: String, len: String?) =
        """{"videoRenderer":{"videoId":"$id","title":{"runs":[{"text":"$title"}]},"ownerText":{"runs":[{"text":"Canal"}]},""" +
            (if (len != null) """"lengthText":{"simpleText":"$len"},""" else "") + """"viewCountText":{"simpleText":"1 vista"}}}"""

    @Test fun leeVideosSinShorts() {
        val json = """{"contents":{"list":[${vr("a1", "Aprender Blender", "12:30")},${vr("b2", "Corto", "0:45")},""" +
            """{"reelShelfRenderer":{"items":[{"videoId":"s1"}]}},${vr("c3", "Curso largo", "1:02:03")},${vr("d4", "En vivo", null)}]}}"""
        val list = YouTube.parsePublic(json)
        assertEquals(listOf("a1", "c3"), list.map { it.id })
        assertEquals("12:30", list[0].length)
        assertEquals(listOf("c3"), YouTube.parsePublic(json, long = true).map { it.id })
        assertEquals(3723, YouTube.seconds("1:02:03"))
    }
}
