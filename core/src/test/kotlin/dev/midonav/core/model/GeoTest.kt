package dev.midonav.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class GeoTest {

    @Test
    fun `distance between known coordinates is roughly correct`() {
        // Berlin Alexanderplatz -> Paris Notre-Dame ~ 878 km
        val berlin = LatLng(52.5219, 13.4132)
        val paris = LatLng(48.8530, 2.3499)
        val d = berlin.distanceTo(paris)
        assertTrue("expected ~878km but was ${d / 1000}", abs(d / 1000.0 - 878.0) < 20.0)
    }

    @Test
    fun `distance to self is zero`() {
        val p = LatLng(50.0, 8.0)
        assertEquals(0.0, p.distanceTo(p), 1e-9)
    }

    @Test
    fun `bearing north is zero`() {
        val a = LatLng(50.0, 8.0)
        val b = LatLng(51.0, 8.0)
        val bearing = a.bearingTo(b)
        assertTrue("expected ~0 but was $bearing", abs(bearing) < 0.5)
    }

    @Test
    fun `bearing east is ninety`() {
        val a = LatLng(50.0, 8.0)
        val b = LatLng(50.0, 9.0)
        val bearing = a.bearingTo(b)
        assertTrue("expected ~90 but was $bearing", abs(bearing - 90.0) < 0.5)
    }

    @Test
    fun `bounding box contains center`() {
        val box = BoundingBox(50.0, 8.0, 51.0, 9.0)
        assertTrue(box.contains(box.center))
        assertTrue(box.contains(LatLng(50.5, 8.5)))
        assertEquals(LatLng(50.5, 8.5), box.center)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `invalid latitude rejected`() {
        LatLng(91.0, 0.0)
    }
}
