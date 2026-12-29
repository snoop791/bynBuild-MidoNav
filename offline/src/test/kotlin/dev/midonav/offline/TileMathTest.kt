package dev.midonav.offline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TileMathTest {

    @Test
    fun knownTileCoordinates() {
        // Berlin (52.52, 13.405) at zoom 14 is tile x=8802, y=5373.
        val berlin = TileMath.coordOf(52.52, 13.405, 14)
        assertEquals(8802, berlin.x)
        assertEquals(5373, berlin.y)
        // Zoom 0 has exactly one tile.
        assertEquals(TileCoord(0, 0, 0), TileMath.coordOf(51.18, 6.44, 0))
    }

    @Test
    fun tmsRowFlipsXyzRow() {
        assertEquals(0, TileMath.tmsRow(0, 0))
        assertEquals(3, TileMath.tmsRow(0, 2))
        assertEquals(0, TileMath.tmsRow(3, 2))
    }

    @Test
    fun countsGrowWithZoom() {
        val z10 = TileMath.count(52.33, 13.09, 52.68, 13.76, 10)
        val z14 = TileMath.count(52.33, 13.09, 52.68, 13.76, 14)
        assertTrue(z14 > z10)
        assertEquals(z10, TileMath.tiles(52.33, 13.09, 52.68, 13.76, 10).size)
    }

    @Test
    fun suggestedZoomRespectsBudget() {
        val berlin = RegionCatalog.byId("berlin")!!
        assertEquals(14, TileMath.suggestedMaxZoom(berlin))
        val deutschland = RegionCatalog.byId("deutschland")!!
        assertTrue(TileMath.suggestedMaxZoom(deutschland) < 14)
        val nrw = RegionCatalog.byId("nordrhein-westfalen")!!
        val zoom = TileMath.suggestedMaxZoom(nrw)
        assertTrue( TileMath.count(nrw, zoom) <= 4_500)
    }

    @Test
    fun surroundingsEntryCoversPoint() {
        val entry = RegionCatalog.surroundings(51.18, 6.44)
        assertTrue(entry.contains(51.18, 6.44))
        assertTrue(entry.contains(51.29, 6.61))
    }
}
