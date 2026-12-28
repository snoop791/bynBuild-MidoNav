package dev.midonav.routing.loader

import dev.midonav.core.model.LatLng
import dev.midonav.core.model.distanceTo
import dev.midonav.routing.model.GraphEdge
import dev.midonav.routing.model.GraphNode
import dev.midonav.routing.model.RoadGraph
import dev.midonav.routing.model.RoadClass
import dev.midonav.routing.model.TurnRestrictionType
import dev.midonav.routing.model.VehicleType

/**
 * Builds an immutable, query-ready [RoadGraph] from raw OSM-derived primitives.
 *
 * - One-way edges contribute a single travel direction.
 * - Two-way edges contribute both directions (sharing one edge id, so turn
 *   restrictions keyed by edge id keep working in either direction).
 * - A spatial [NearestNodeIndex] is attached for fast "snap to road".
 */
object GraphBuilder {

    fun build(
        nodes: List<GraphNode>,
        edges: List<GraphEdge>,
        restrictions: List<RoadGraph.TurnRestriction>,
    ): RoadGraph {
        val nodeMap = nodes.associateBy { it.id }
        val edgeMap = edges.associateBy { it.id }

        val adjacency = HashMap<Long, MutableList<RoadGraph.EdgeRef>>()
        fun add(from: Long, ref: RoadGraph.EdgeRef) {
            adjacency.getOrPut(from) { mutableListOf() }.add(ref)
        }

        for (e in edges) {
            require(e.from in nodeMap) { "edge ${e.id} references missing node ${e.from}" }
            require(e.to in nodeMap) { "edge ${e.id} references missing node ${e.to}" }
            add(e.from, RoadGraph.EdgeRef(e, e.to, forward = true))
            if (!e.oneway) {
                add(e.to, RoadGraph.EdgeRef(e, e.from, forward = false))
            }
        }

        val restrictionsByNode = restrictions.groupBy { it.at }
        return RoadGraph(nodeMap, edgeMap, adjacency, restrictionsByNode)
    }
}

/**
 * Uniform-grid spatial index for nearest-node queries. Keeps routing snappy
 * even with hundreds of thousands of nodes, by only scanning the relevant
 * geographic cell instead of the whole graph.
 */
class NearestNodeIndex(private val graph: RoadGraph, private val cellSizeDeg: Double = 0.02) {

    private val cells = HashMap<Long, MutableList<Long>>()

    init {
        for ((id, node) in graph.nodes) {
            cells.getOrPut(cellKey(node.lat, node.lon)) { mutableListOf() }.add(id)
        }
    }

    private fun cellKey(lat: Double, lon: Double): Long {
        val x = (lon / cellSizeDeg).toLong()
        val y = (lat / cellSizeDeg).toLong()
        // Pack two 32-bit signed-ish values into one long.
        return (x shl 32) or (y and 0xffffffffL)
    }

    fun nearest(p: LatLng): Long? {
        val cx = (p.longitude / cellSizeDeg).toLong()
        val cy = (p.latitude / cellSizeDeg).toLong()
        var best: Long? = null
        var bestD = Double.POSITIVE_INFINITY
        // Expand ring by ring until we find candidates, then verify against a
        // slightly larger ring to avoid edge-of-cell misses.
        for (ring in 0..4) {
            for (dx in -ring..ring) for (dy in -ring..ring) {
                if (ring > 0 && kotlin.math.max(kotlin.math.abs(dx), kotlin.math.abs(dy)) != ring) continue
                val key = ((cx + dx) shl 32) or ((cy + dy) and 0xffffffffL)
                val bucket = cells[key] ?: continue
                for (id in bucket) {
                    val d = graph.nodes[id]!!.position.distanceTo(p)
                    if (d < bestD) {
                        bestD = d
                        best = id
                    }
                }
            }
            if (best != null && ring >= 1) break
        }
        if (best != null) return best
        // Fallback: exhaustive scan so a far-away point still snaps to the true
        // nearest node instead of an arbitrary one.
        var fallback: Long? = null
        var fallbackD = Double.POSITIVE_INFINITY
        for ((id, node) in graph.nodes) {
            val d = node.position.distanceTo(p)
            if (d < fallbackD) {
                fallbackD = d
                fallback = id
            }
        }
        return fallback
    }
}
