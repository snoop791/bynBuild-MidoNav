package dev.midonav.navigation

import dev.midonav.core.model.LatLng
import dev.midonav.routing.RoutePlanner
import dev.midonav.routing.loader.GraphBuilder
import dev.midonav.routing.model.GraphEdge
import dev.midonav.routing.model.GraphNode
import dev.midonav.routing.model.RoadClass
import dev.midonav.routing.model.VehicleProfile
import dev.midonav.routing.model.VehicleType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationEngineTest {

    private fun straightRoute(): dev.midonav.routing.RouteResult {
        // Three nodes west -> east at 50°N: 1 - 2 - 3
        val nodes = listOf(
            GraphNode(1, 50.0, 7.0),
            GraphNode(2, 50.0, 7.001),
            GraphNode(3, 50.0, 7.002),
        )
        val edges = listOf(
            GraphEdge(10, 1, 2, 71.5, RoadClass.RESIDENTIAL, 50.0, false, VehicleType.entries.toSet(), false, false),
            GraphEdge(11, 2, 3, 71.5, RoadClass.RESIDENTIAL, 50.0, false, VehicleType.entries.toSet(), false, false),
        )
        val graph = GraphBuilder.build(nodes, edges, emptyList())
        val route = RoutePlanner(graph).route(
            LatLng(50.0, 7.0), LatLng(50.0, 7.002), VehicleProfile.forVehicle(VehicleType.CAR),
        )
        assertNotNull(route)
        return route!!
    }

    private fun fix(lat: Double, lon: Double) = LocationFix(
        position = LatLng(lat, lon), speedMps = 11.0, bearingDeg = 90.0,
        accuracyMeters = 5f, timeMillis = 0L, provider = "test",
    )

    @Test
    fun `progress advances along route`() {
        val engine = NavigationEngine(straightRoute())
        val atStart = engine.onFix(fix(50.0, 7.0))
        assertEquals(0.0, atStart.progressMeters, 20.0)
        assertTrue(atStart.remainingMeters > 100.0)

        val midway = engine.onFix(fix(50.0, 7.001))
        assertTrue("progress ${midway.progressMeters}", midway.progressMeters in 40.0..110.0)
        assertFalse(midway.offRoute)
        assertFalse(midway.arrived)
    }

    @Test
    fun `arrival detected at destination`() {
        val engine = NavigationEngine(straightRoute())
        val end = engine.onFix(fix(50.0, 7.002))
        assertTrue(end.arrived)
        assertTrue(end.remainingMeters < 30.0)
    }

    @Test
    fun `off route needs sustained deviation`() {
        val engine = NavigationEngine(straightRoute())
        val far = fix(50.01, 7.001) // ~1.1 km north of the route
        val first = engine.onFix(far)
        assertFalse(first.offRoute)
        engine.onFix(far)
        val third = engine.onFix(far)
        assertTrue(third.offRoute)
    }

    @Test
    fun `speed limit comes from current edge`() {
        val engine = NavigationEngine(straightRoute())
        val state = engine.onFix(fix(50.0, 7.0005))
        assertEquals(50.0, state.speedLimitKmh ?: -1.0, 0.1)
    }
}
