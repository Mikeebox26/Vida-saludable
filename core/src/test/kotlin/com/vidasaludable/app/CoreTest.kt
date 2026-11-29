package com.vidasaludable.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class CoreTest {

    @Test
    fun bloqueaSitiosAdultosYNoLosNormales() {
        assertTrue(Blocklist.isBlocked("www.pornhub.com"))
        assertTrue(Blocklist.isBlocked("algo.xvideos.com"))
        assertFalse(Blocklist.isBlocked("www.wikipedia.org"))
        assertEquals("forcesafesearch.google.com", Blocklist.safeSearchTarget("www.google.com"))
        assertEquals("restrict.youtube.com", Blocklist.safeSearchTarget("www.youtube.com"))
    }

    @Test
    fun bloqueaAnunciosAdultosYSitiosDelUsuario() {
        assertTrue(Blocklist.isBlocked("syndication.exoclick.com"))
        assertTrue(Blocklist.isBlocked("popads.net"))
        assertEquals("ejemplo.com", Blocklist.normalizeSite("https://www.Ejemplo.com/ruta?x=1"))
        assertEquals("", Blocklist.normalizeSite("no es un sitio"))
        Blocklist.userSites = setOf("https://www.sitio-malo.net/a")
        assertTrue(Blocklist.isBlocked("m.sitio-malo.net"))
        assertTrue("sitio-malo.net" in Blocklist.BLOCKED_SITES)
        Blocklist.userSites = emptySet()
        assertFalse(Blocklist.isBlocked("sitio-malo.net"))
    }

    @Test
    fun detectaBusquedasConTrucos() {
        assertTrue(ExplicitText.isExplicit("p0rn0"))
        assertFalse(ExplicitText.isExplicit("receta de arroz con pollo"))
    }

    @Test
    fun leeConsultaDnsSinCabeceraIp() {
        val query = Dns.buildQuery(0x1234, "www.pornhub.com", Dns.TYPE_A)
        val q = assertNotNull(Dns.parsePayload(query, query.size))
        assertEquals("www.pornhub.com", q.name)
        assertEquals(Dns.TYPE_A, q.qtype)
        val nx = Dns.nxdomain(q)
        assertEquals(0x1234, Dns.id(nx))
        assertEquals(3, nx[3].toInt() and 0x0F) // NXDOMAIN
    }

    @Test
    fun temasPorTurnos() {
        assertEquals(HealthyVideos.TOPICS[0], Shared.nextTopic(emptySet(), 0))
        assertEquals("b", Shared.nextTopic(setOf("b", "a"), 1))
    }
}
