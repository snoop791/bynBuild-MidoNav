package dev.midonav.routing

import dev.midonav.core.model.LatLng
import dev.midonav.core.model.distanceTo
import dev.midonav.routing.algorithm.Router
import dev.midonav.routing.instructions.InstructionGenerator
import dev.midonav.routing.instructions.InstructionType
import dev.midonav.routing.instructions.TurnModifier
import dev.midonav.routing.loader.GraphBuilder
import dev.midonav.routing.loader.NearestNodeIndex
import dev.midonav.routing.model.GraphEdge
import dev.midonav.routing.model.GraphNode
import dev.midonav.routing.model.RoadClass
import dev.midonav.routing.model.RoadGraph
import dev.midonav.routing.model.RouteStrategy
import dev.midonav.routing.model.TurnRestrictionType
import dev.midonav.routing.model.VehicleProfile
import dev.midonav.routing.model.VehicleType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private fun grid(): RoadGraph {
    val nodes = (1L..9L).map { GraphNode(it, 50.0 + (it - 1) / 3 * 0.001, 7.0 + (it - 1) % 3 * 0.001) }
    val pos = nodes.associateBy { it.id }
    fun e(id: Long, from: Long, to: Long): GraphEdge {
        val d = pos.getValue(from).position.distanceTo(pos.getValue(to).position)
        return GraphEdge(id, from, to, d, RoadClass.RESIDENTIAL, 50.0, false, VehicleType.entries.toSet(), false, false)
    }
    val edges = mutableListOf<GraphEdge>()
    var eid = 100L
    // horizontal + vertical connections on a 3x3 grid
    for (i in 0..2) for (j in 0..2) {
        val id = (i * 3 + j + 1).toLong()
        if (j < 2) edges.add(e(eid++, id, id + 1))
        if (i < 2) edges.add(e(eid++, id, id + 3))
    }
    return GraphBuilder.build(nodes, edges, emptyList())
}

class RouterTest {

    @Test
    fun `shortest path on grid is Manhattan distance`() {
        val g = grid()
        val car = VehicleProfile.forVehicle(VehicleType.CAR)
        val route = Router.findRoute(g, car, 1, 9, RouteStrategy.SHORTEST.costOf(car))!!
        assertNotNull(route)
        // 4 segments: (1,1)->(1,3)->...->(3,3): exactly 4 edges
        assertEquals(4, route.edgePath.size)
        // Manhattan: 2 latitude segments (~111 m each at 50°N) + 2 longitude
        // segments (~71.5 m each at 50°N) = ~365 m.
        assertTrue("expected ~365m but was ${route.distanceMeters}", route.distanceMeters in 350.0..385.0)
    }

    @Test
    fun `car takes short motorway, foot is forced around it`() {
        // A(1) -motorway- B(2); A(1)-resid- C(3)-resid- B(2)
        val nodes = listOf(GraphNode(1, 50.0, 7.0), GraphNode(2, 50.002, 7.0), GraphNode(3, 50.0, 7.002))
        val motorway = GraphEdge(10, 1, 2, 100.0, RoadClass.MOTORWAY, 120.0, false, VehicleType.entries.toSet(), false, false)
        val aC = GraphEdge(11, 1, 3, 200.0, RoadClass.RESIDENTIAL, 50.0, false, VehicleType.entries.toSet(), false, false)
        val cB = GraphEdge(12, 3, 2, 200.0, RoadClass.RESIDENTIAL, 50.0, false, VehicleType.entries.toSet(), false, false)
        val g = GraphBuilder.build(nodes, listOf(motorway, aC, cB), emptyList())

        val carDist = Router.findRoute(g, VehicleProfile.forVehicle(VehicleType.CAR), 1, 2, { e -> e.distanceMeters })!!.distanceMeters
        val footDist = Router.findRoute(g, VehicleProfile.forVehicle(VehicleType.FOOT), 1, 2, { e -> e.distanceMeters })!!.distanceMeters

        assertEquals(100.0, carDist, 0.5)
        assertEquals(400.0, footDist, 0.5) // foot cannot use motorway
    }

    @Test
    fun `turn restriction forces detour`() {
        // A(1) - M(2) - B(3) and M - C(4) - B(3)
        val nodes = listOf(
            GraphNode(1, 50.0, 7.0),
            GraphNode(2, 50.0, 7.001),
            GraphNode(3, 50.001, 7.001),
            GraphNode(4, 50.0, 7.002),
        )
        val aM = GraphEdge(10, 1, 2, 100.0, RoadClass.RESIDENTIAL, 50.0, false, VehicleType.entries.toSet(), false, false)
        val mB = GraphEdge(11, 2, 3, 100.0, RoadClass.RESIDENTIAL, 50.0, false, VehicleType.entries.toSet(), false, false)
        val mC = GraphEdge(12, 2, 4, 100.0, RoadClass.RESIDENTIAL, 50.0, false, VehicleType.entries.toSet(), false, false)
        val cB = GraphEdge(13, 4, 3, 100.0, RoadClass.RESIDENTIAL, 50.0, false, VehicleType.entries.toSet(), false, false)
        val restriction = RoadGraph.TurnRestriction(2, 10, 11, TurnRestrictionType.NO_LEFT)
        val g = GraphBuilder.build(nodes, listOf(aM, mB, mC, cB), listOf(restriction))

        val car = VehicleProfile.forVehicle(VehicleType.CAR)
        val route = Router.findRoute(g, car, 1, 3, { e -> e.distanceMeters })!!
        // Must avoid the A->M->B turn and go A->M->C->B (300 m).
        assertEquals(300.0, route.distanceMeters, 0.5)
        assertEquals(listOf(10L, 12L, 13L), route.edgePath)
    }

    @Test
    fun `L turn produces a left instruction`() {
        val nodes = listOf(
            GraphNode(1, 50.0, 7.0),
            GraphNode(2, 50.0, 7.001), // east of 1
            GraphNode(3, 50.001, 7.001), // north of 2
        )
        val sC = GraphEdge(10, 1, 2, 100.0, RoadClass.RESIDENTIAL, 50.0, false, VehicleType.entries.toSet(), false, false)
        val cG = GraphEdge(11, 2, 3, 100.0, RoadClass.RESIDENTIAL, 50.0, false, VehicleType.entries.toSet(), false, false)
        val g = GraphBuilder.build(nodes, listOf(sC, cG), emptyList())
        val car = VehicleProfile.forVehicle(VehicleType.CAR)
        val route = Router.findRoute(g, car, 1, 3, { e -> e.distanceMeters })!!
        val instr = InstructionGenerator.generate(g, route, "en")
        val turn = instr.first { it.type == InstructionType.TURN }
        assertEquals(TurnModifier.LEFT, turn.modifier)
    }

    @Test
    fun `alternatives returns distinct routes`() {
        val g = grid()
        val planner = RoutePlanner(g)
        val alts = planner.alternatives(LatLng(50.0, 7.0), LatLng(50.002, 7.002), VehicleProfile.forVehicle(VehicleType.CAR), count = 2)
        assertTrue(alts.size >= 2)
        // Two alternatives should differ in geometry.
        val first = alts[0].nodePath
        val second = alts[1].nodePath
        assertTrue(first != second)
    }

    @Test
    fun `nearest node index finds the closest node`() {
        val g = grid()
        val idx = NearestNodeIndex(g)
        // A point just south-east of node 5 (center) should snap to node 5.
        val near = idx.nearest(LatLng(50.001 + 0.0001, 7.001 + 0.0001))
        assertEquals(5L, near)
    }
}
