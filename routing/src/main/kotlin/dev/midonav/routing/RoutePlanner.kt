package dev.midonav.routing

import dev.midonav.core.locale.AppLanguage
import dev.midonav.core.model.LatLng
import dev.midonav.routing.instructions.InstructionGenerator
import dev.midonav.routing.loader.NearestNodeIndex
import dev.midonav.routing.model.GraphEdge
import dev.midonav.routing.model.RoadGraph
import dev.midonav.routing.model.RouteStrategy
import dev.midonav.routing.model.VehicleProfile
import dev.midonav.routing.algorithm.Router
import kotlinx.datetime.Clock
import kotlinx.datetime.DateTimePeriod
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus

/**
 * High-level, offline route planner. Snaps coordinates to the road network,
 * runs A*, and turns the result into a displayable [RouteResult] with
 * human-readable, localized manouvers. No network access whatsoever.
 */
class RoutePlanner(private val graph: RoadGraph) {

    private val index = NearestNodeIndex(graph)

    /** Compute the best route for the given strategy. */
    fun route(
        start: LatLng,
        goal: LatLng,
        profile: VehicleProfile,
        strategy: RouteStrategy = RouteStrategy.FASTEST,
        lang: AppLanguage = AppLanguage.EN,
    ): RouteResult? {
        val s = index.nearest(start) ?: return null
        val g = index.nearest(goal) ?: return null
        val prof = strategy.toProfile(profile)
        val raw = Router.findRoute(graph, prof, s, g, strategy.costOf(prof)) ?: return null
        return toResult(raw, lang)
    }

    /**
     * Compute the best route plus up to [count] distinct alternatives.
     * Alternatives are found by penalizing edges already used by previously
     * discovered routes, then re-running A* — a standard "penalty" heuristic.
     */
    fun alternatives(
        start: LatLng,
        goal: LatLng,
        profile: VehicleProfile,
        strategy: RouteStrategy = RouteStrategy.FASTEST,
        lang: AppLanguage = AppLanguage.EN,
        count: Int = 2,
    ): List<RouteResult> {
        val results = mutableListOf<RouteResult>()
        val penalized = HashSet<Long>()
        repeat(count + 1) {
            val s = index.nearest(start) ?: return results
            val g = index.nearest(goal) ?: return results
            val prof = strategy.toProfile(profile)
            val baseCost = strategy.costOf(prof)
            val costOf: (GraphEdge) -> Double = { e ->
                baseCost(e) * (if (e.id in penalized) 1e6 else 1.0)
            }
            val raw = Router.findRoute(graph, prof, s, g, costOf) ?: return results
            val result = toResult(raw, lang)
            if (results.any { it.distanceMeters == result.distanceMeters && it.nodePath == result.nodePath }) {
                return results
            }
            results.add(result)
            penalized.addAll(raw.edgePath)
        }
        return results
    }

    private fun toResult(raw: Router.Route, lang: AppLanguage): RouteResult {
        val points = raw.nodePath.mapNotNull { graph.nodes[it]?.position }
        val edges = raw.edgePath.mapNotNull { graph.edges[it] }
        val instructions = InstructionGenerator.generate(graph, raw, lang.code)
        return RouteResult(
            nodePath = raw.nodePath,
            points = points,
            edges = edges,
            distanceMeters = raw.distanceMeters,
            durationSeconds = raw.durationSeconds,
            instructions = instructions,
        )
    }
}

/**
 * A fully computed, offline route ready for map display and voice guidance.
 */
data class RouteResult(
    val nodePath: List<Long>,
    val points: List<LatLng>,
    val edges: List<GraphEdge>,
    val distanceMeters: Double,
    val durationSeconds: Double,
    val instructions: List<dev.midonav.routing.instructions.Instruction>,
) {
    /** Estimated time of arrival from [from] (uses the device time zone). */
    fun eta(from: Instant = Clock.System.now()): Instant =
        from.plus(
            DateTimePeriod(seconds = durationSeconds.toInt()),
            TimeZone.currentSystemDefault(),
        )
}
