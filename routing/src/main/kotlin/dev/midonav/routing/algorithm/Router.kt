package dev.midonav.routing.algorithm

import dev.midonav.core.model.LatLng
import dev.midonav.core.model.distanceTo
import dev.midonav.routing.model.RoadGraph
import dev.midonav.routing.model.VehicleProfile
import dev.midonav.routing.model.GraphEdge
import dev.midonav.routing.model.TurnRestrictionType
import java.util.PriorityQueue

/**
 * A* shortest-path router over [RoadGraph].
 *
 * Fully offline: it only reads the in-memory graph, never the network. Supports
 * turn restrictions, per-vehicle access and cost penalties, and an arbitrary
 * edge cost function (time for "fastest", distance for "shortest", etc.).
 *
 * The heuristic is the great-circle distance divided by the vehicle's maximum
 * attainable speed, which is admissible (never overestimates remaining cost),
 * guaranteeing an optimal path.
 */
object Router {

    data class Route(
        val nodePath: List<Long>,
        val edgePath: List<Long>,
        val distanceMeters: Double,
        val durationSeconds: Double,
    )

    // Search state = (node, viaEdgeId, viaForward). viaEdgeId = -1 at start.
    private data class State(val node: Long, val viaEdge: Long, val viaForward: Boolean)

    private data class PQEntry(
        val state: State,
        val g: Double,
        val f: Double,
        val parent: PQEntry?,
        val edgeUsed: Long,
        val forwardUsed: Boolean,
    )

    fun findRoute(
        graph: RoadGraph,
        profile: VehicleProfile,
        startNode: Long,
        goalNode: Long,
        costOf: (GraphEdge) -> Double,
        maxExpansions: Int = 2_000_000,
    ): Route? {
        require(startNode in graph.nodes) { "start node not in graph" }
        require(goalNode in graph.nodes) { "goal node not in graph" }
        if (startNode == goalNode) return Route(listOf(startNode), emptyList(), 0.0, 0.0)

        val goalPos = graph.nodes[goalNode]!!.position
        val maxSpeedMps = (profile.defaultSpeedKmh.values.maxOrNull() ?: 50.0)
            .coerceAtLeast(130.0) / 3.6 // conservative upper bound -> admissible

        fun heuristic(nodeId: Long): Double {
            val p = graph.nodes[nodeId]!!.position
            return p.distanceTo(goalPos) / maxSpeedMps
        }

        val open = PriorityQueue<PQEntry>(compareBy { it.f })
        val bestG = HashMap<State, Double>()

        val startState = State(startNode, -1L, true)
        open.add(PQEntry(startState, 0.0, heuristic(startNode), null, -1L, true))
        bestG[startState] = 0.0

        var expansions = 0
        while (open.isNotEmpty()) {
            if (++expansions > maxExpansions) return null
            val current = open.poll() ?: break

            if (current.state.node == goalNode) {
                return reconstruct(graph, current, profile)
            }
            // Skip stale entries.
            if (bestG[current.state] != null && bestG[current.state]!! < current.g - 1e-9) continue

            val neighbors = graph.adjacency[current.state.node].orEmpty()
            for (ref in neighbors) {
                val edge = ref.edge
                if (!profile.canTraverse(edge)) continue

                // Turn-restriction check at the current node.
                if (current.state.viaEdge != -1L) {
                    val forbidden = graph.restrictions[current.state.node].orEmpty().any { r ->
                        r.fromEdge == current.state.viaEdge &&
                            r.toEdge == edge.id &&
                            // Only applies when we traversed the "from" edge forward.
                            (current.state.viaForward) &&
                            when (r.type) {
                                TurnRestrictionType.NO_LEFT,
                                TurnRestrictionType.NO_RIGHT,
                                TurnRestrictionType.NO_STRAIGHT,
                                TurnRestrictionType.NO_U_TURN,
                                TurnRestrictionType.ONLY_STRAIGHT,
                                -> true
                            }
                    }
                    if (forbidden) continue
                }

                val tentativeG = current.g + costOf(edge)
                val nextState = State(ref.target, edge.id, ref.forward)
                val known = bestG[nextState]
                if (known == null || tentativeG < known - 1e-9) {
                    bestG[nextState] = tentativeG
                    val f = tentativeG + heuristic(ref.target)
                    open.add(PQEntry(nextState, tentativeG, f, current, edge.id, ref.forward))
                }
            }
        }
        return null
    }

    private fun reconstruct(graph: RoadGraph, end: PQEntry, profile: VehicleProfile): Route {
        val nodePath = mutableListOf<Long>()
        val edgePath = mutableListOf<Long>()
        var cur: PQEntry? = end
        var distance = 0.0
        var durationSeconds = 0.0
        while (cur != null) {
            nodePath.add(cur.state.node)
            if (cur.edgeUsed != -1L) {
                edgePath.add(cur.edgeUsed)
                val edge = graph.edges[cur.edgeUsed]
                if (edge != null) {
                    distance += edge.distanceMeters
                    durationSeconds += profile.travelSeconds(edge)
                }
            }
            cur = cur.parent
        }
        nodePath.reverse()
        edgePath.reverse()
        return Route(nodePath, edgePath, distance, durationSeconds)
    }

    /** Pick the graph node physically closest to [p] using a linear scan. */
    fun nearestNode(graph: RoadGraph, p: LatLng): Long? {
        var best: Long? = null
        var bestD = Double.POSITIVE_INFINITY
        for ((id, node) in graph.nodes) {
            val d = node.position.distanceTo(p)
            if (d < bestD) {
                bestD = d
                best = id
            }
        }
        return best
    }
}
