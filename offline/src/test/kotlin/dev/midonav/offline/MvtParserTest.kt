package dev.midonav.offline

import org.junit.Assert.assertTrue
import org.junit.Test

class MvtParserTest {

    @Test
    fun parsesRealOpenFreeMapTile() {
        val bytes = javaClass.getResourceAsStream("/tile14.mvt")!!.readBytes()
        val places = MvtParser.parseTilePlaces(bytes, 14, 8488, 5471)
        assertTrue("expected places, got ${places.size}", places.isNotEmpty())
        assertTrue(places.any { it.name.contains("Korschenbroich") })
        assertTrue(
            "expected street names, got ${places.count { it.category == "address" }}",
            places.count { it.category == "address" } > 20,
        )
        assertTrue(places.all { it.lat in 51.1..51.3 && it.lon in 6.4..6.7 })
    }
}
