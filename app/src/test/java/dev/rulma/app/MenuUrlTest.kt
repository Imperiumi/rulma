package dev.rulma.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MenuUrlTest {

    @Test
    fun upgradesCleartextLinksToHttps() {
        assertEquals(
            "https://fi.jamix.cloud/apps/menuservice/rest/haku/menu/1/2",
            normalizeMenuUrl("http://fi.jamix.cloud/apps/menuservice/rest/haku/menu/1/2")
        )
    }

    @Test
    fun addsHttpsToBareHosts() {
        assertEquals(
            "https://school.example.fi/menu",
            normalizeMenuUrl("school.example.fi/menu")
        )
    }

    @Test
    fun keepsHttpsLinks() {
        assertEquals(
            "https://school.example.fi/rss",
            normalizeMenuUrl("  https://school.example.fi/rss  ")
        )
    }

    @Test
    fun rejectsNonHttpsSchemes() {
        assertNull(normalizeMenuUrl("ftp://school.example.fi/menu"))
        assertNull(normalizeMenuUrl("javascript:alert(1)"))
    }

    @Test
    fun rejectsBlankAndMalformedValues() {
        assertNull(normalizeMenuUrl(""))
        assertNull(normalizeMenuUrl("   "))
        assertNull(normalizeMenuUrl("https://"))
        assertNull(normalizeMenuUrl("https://not a host"))
    }
}
