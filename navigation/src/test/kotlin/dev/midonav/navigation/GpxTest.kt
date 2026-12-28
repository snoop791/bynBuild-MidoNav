package dev.midonav.navigation

import dev.midonav.core.model.LatLng
import org.junit.Assert.assertEquals
import org.junit.Test

class GpxTest {

    @Test
    fun `export then import round trips`() {
        val points = listOf(LatLng(50.0, 7.0), LatLng(50.001, 7.001), LatLng(51.5, 8.25))
        val xml = Gpx.export(points)
        val parsed = Gpx.import(xml)
        assertEquals(points, parsed)
    }

    @Test
    fun `imports waypoints and rtepts`() {
        val xml = """
            <gpx><wpt lat="1.5" lon="2.5"><name>A</name></wpt>
            <rte><rtept lat="3.5" lon="4.5"/></rte>
            <trk><trkseg><trkpt lat="5.5" lon="6.5"/></trkseg></trk></gpx>
        """.trimIndent()
        val parsed = Gpx.import(xml)
        assertEquals(listOf(LatLng(1.5, 2.5), LatLng(3.5, 4.5), LatLng(5.5, 6.5)), parsed)
    }

    @Test
    fun `invalid coordinates are skipped`() {
        val xml = """<trkpt lat="999" lon="7.0"/><trkpt lat="50.0" lon="7.0"/>"""
        assertEquals(listOf(LatLng(50.0, 7.0)), Gpx.import(xml))
    }
}
