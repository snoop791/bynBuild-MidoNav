package dev.midonav.search

import dev.midonav.core.model.LatLng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflinePlaceIndexTest {

    private val index = OfflinePlaceIndex(
        listOf(
            Place(id = "1", name = "Café München", category = PlaceCategory.CAFE, lat = 48.137, lon = 11.582, city = "München"),
            Place(id = "2", name = "Shell Tankstelle", category = PlaceCategory.FUEL, lat = 48.14, lon = 11.58, city = "München", street = "Hauptstraße", houseNumber = "12"),
            Place(id = "3", name = "Klinikum Nord", category = PlaceCategory.HOSPITAL, lat = 48.2, lon = 11.6, city = "München"),
            Place(id = "4", name = "Ladestation Stadtwerke", category = PlaceCategory.CHARGING, lat = 48.138, lon = 11.583, city = "München", operator = "Stadtwerke", tags = mapOf("power" to "50kW")),
        ),
    )

    @Test
    fun `diacritic folded query matches`() {
        val hits = index.search("cafe munchen")
        assertEquals("1", hits.firstOrNull()?.place?.id)
    }

    @Test
    fun `category filter works`() {
        val hits = index.search("munchen", category = PlaceCategory.FUEL)
        assertEquals(1, hits.size)
        assertEquals("2", hits[0].place.id)
    }

    @Test
    fun `address token matches`() {
        val hits = index.search("hauptstrasse 12")
        assertEquals("2", hits.firstOrNull()?.place?.id)
    }

    @Test
    fun `radius filter works`() {
        val near = LatLng(48.137, 11.582)
        val hits = index.search("klinikum", near = near, radiusMeters = 1000.0)
        assertTrue(hits.isEmpty())
        val wide = index.search("klinikum", near = near, radiusMeters = 20_000.0)
        assertEquals(1, wide.size)
    }

    @Test
    fun `nearby returns sorted charging stations`() {
        val near = LatLng(48.137, 11.582)
        val result = index.nearby(PlaceCategory.CHARGING, near, 5000.0)
        assertEquals(listOf("4"), result.map { it.id })
    }

    @Test
    fun `every query token must match`() {
        assertTrue(index.search("cafe berlin").isEmpty())
    }
}
