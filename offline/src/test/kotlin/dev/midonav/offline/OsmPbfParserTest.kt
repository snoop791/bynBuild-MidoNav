package dev.midonav.offline

import org.junit.Assert.assertTrue
import org.junit.Test

class OsmPbfParserTest {

    @Test
    fun extractsPlacesFromRealGeofabrikSample() {
        val stream = javaClass.getResourceAsStream("/monaco-sample.pbf")!!
        val places = OsmPbfParser.parsePlaces(stream, maxPlaces = 100_000)
        assertTrue("expected many places, got ${places.size}", places.size > 100)
        assertTrue(places.all { it.lat in 43.6..43.85 && it.lon in 7.3..7.5 })
        assertTrue(places.any { it.tags["addr:street"] != null })
        assertTrue(places.any { it.tags["amenity"] != null || it.tags["tourism"] != null })
    }
}
