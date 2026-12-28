package dev.midonav.navigation

import dev.midonav.core.locale.AppLanguage
import dev.midonav.core.model.LatLng
import dev.midonav.routing.RoutePlanner
import dev.midonav.routing.RouteResult
import dev.midonav.routing.instructions.Instruction
import dev.midonav.routing.instructions.InstructionType
import dev.midonav.routing.model.RouteStrategy
import dev.midonav.routing.model.VehicleProfile
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/** Live navigation snapshot computed from a GPS fix. */
data class NavState(
    val progressMeters: Double,
    val remainingMeters: Double,
    val nextInstruction: Instruction?,
    val nextInstructionDistanceMeters: Double?,
    val speedLimitKmh: Double?,
    val distanceToRouteMeters: Double,
    val offRoute: Boolean,
    val arrived: Boolean,
    val currentSpeedMps: Double?,
)

/**
 * Pure turn-by-turn progress tracker. Projects each GPS fix onto the route
 * polyline, tracks how far along the driver is, detects off-route driving
 * (with hysteresis so a single noisy fix cannot trigger a reroute), and
 * exposes the next maneuver + speed limit. No Android dependencies — fully
 * unit-testable on the JVM.
 */
class NavigationEngine(private val route: RouteResult) {

    private val points: List<LatLng> = route.points
    private val segmentLengths: List<Double>
    private val prefixMeters: List<Double> // prefix[i] = distance from start to point i
    private val instructionDistances: List<Pair<Instruction, Double>>

    private var currentSegment = 0
    private var offRouteStreak = 0
    private var lastState: NavState? = null

    init {
        require(points.size >= 2) { "route needs at least two points" }
        val lengths = mutableListOf<Double>()
        val prefix = mutableListOf(0.0)
        for (i in 1 until points.size) {
            val len = distanceMeters(points[i - 1], points[i])
            lengths.add(len)
            prefix.add(prefix.last() + len)
        }
        segmentLengths = lengths
        prefixMeters = prefix

        val nodeIndexById = route.nodePath.withIndex().associate { (index, id) -> id to index }
        instructionDistances = route.instructions.mapNotNull { instruction ->
            val index = nodeIndexById[instruction.nodeId] ?: return@mapNotNull null
            instruction to prefixMeters[index]
        }.sortedBy { it.second }
    }

    val totalMeters: Double get() = prefixMeters.last()

    fun onFix(fix: LocationFix): NavState {
        val projection = project(fix.position)
        val progress = projection.alongMeters
        val remaining = (totalMeters - progress).coerceAtLeast(0.0)

        if (projection.distanceMeters > OFF_ROUTE_METERS) offRouteStreak++ else offRouteStreak = 0
        val offRoute = offRouteStreak >= 3

        val next = instructionDistances.firstOrNull { it.second > progress - ARRIVE_WINDOW_METERS }
        val nextDistance = next?.let { (it.second - progress).coerceAtLeast(0.0) }

        val edge = route.edges.getOrNull(projection.segmentIndex)
        val limit = edge?.maxSpeedKmh?.takeIf { it > 0.0 }

        val arrived = (remaining <= ARRIVE_WINDOW_METERS && !offRoute && next?.first?.type == InstructionType.ARRIVE) ||
            remaining <= 5.0
        val state = NavState(
            progressMeters = progress,
            remainingMeters = remaining,
            nextInstruction = next?.first,
            nextInstructionDistanceMeters = nextDistance,
            speedLimitKmh = limit,
            distanceToRouteMeters = projection.distanceMeters,
            offRoute = offRoute,
            arrived = arrived,
            currentSpeedMps = fix.speedMps,
        )
        lastState = state
        return state
    }

    fun lastState(): NavState? = lastState

    fun reset() {
        currentSegment = 0
        offRouteStreak = 0
        lastState = null
    }

    private data class Projection(val segmentIndex: Int, val alongMeters: Double, val distanceMeters: Double)

    private fun project(p: LatLng): Projection {
        var bestSegment = currentSegment
        var bestAlong = 0.0
        var bestDistance = Double.POSITIVE_INFINITY
        // Search from a little behind the current segment to the end of the route.
        val from = max(0, currentSegment - 2)
        for (i in from until segmentLengths.size) {
            val a = points[i]
            val b = points[i + 1]
            val segLen = segmentLengths[i]
            val t = if (segLen <= 0.0) 0.0 else {
                val abx = metersX(b.longitude - a.longitude, a.latitude)
                val aby = metersY(b.latitude - a.latitude)
                val apx = metersX(p.longitude - a.longitude, a.latitude)
                val apy = metersY(p.latitude - a.latitude)
                val denom = abx * abx + aby * aby
                if (denom <= 0.0) 0.0 else ((apx * abx + apy * aby) / denom).coerceIn(0.0, 1.0)
            }
            val closest = LatLng(
                a.latitude + (b.latitude - a.latitude) * t,
                a.longitude + (b.longitude - a.longitude) * t,
            )
            val d = distanceMeters(p, closest)
            if (d < bestDistance) {
                bestDistance = d
                bestSegment = i
                bestAlong = prefixMeters[i] + t * segLen
            }
        }
        currentSegment = bestSegment
        return Projection(bestSegment, bestAlong, bestDistance)
    }

    companion object {
        /** Distance from the route polyline that counts as "off route". */
        const val OFF_ROUTE_METERS = 60.0
        const val ARRIVE_WINDOW_METERS = 25.0

        /** Plans a multi-stop trip as a chain of single legs (also used for EV charging stops). */
        fun planLegs(
            planner: RoutePlanner,
            stops: List<LatLng>,
            profile: VehicleProfile,
            strategy: RouteStrategy = RouteStrategy.FASTEST,
            lang: AppLanguage = AppLanguage.EN,
        ): List<RouteResult>? {
            if (stops.size < 2) return null
            val legs = mutableListOf<RouteResult>()
            for (i in 0 until stops.size - 1) {
                val leg = planner.route(stops[i], stops[i + 1], profile, strategy, lang) ?: return null
                legs.add(leg)
            }
            return legs
        }

        private fun metersX(deltaLonDeg: Double, atLatitude: Double): Double {
            val r = 6_371_000.0
            return r * Math.toRadians(deltaLonDeg) * cos(Math.toRadians(atLatitude))
        }

        private fun metersY(deltaLatDeg: Double): Double =
            6_371_000.0 * Math.toRadians(deltaLatDeg)

        private fun distanceMeters(a: LatLng, b: LatLng): Double {
            val dLat = Math.toRadians(b.latitude - a.latitude)
            val dLon = Math.toRadians(b.longitude - a.longitude)
            val h = sin(dLat / 2).pow2() +
                cos(Math.toRadians(a.latitude)) * cos(Math.toRadians(b.latitude)) * sin(dLon / 2).pow2()
            return 2 * 6_371_000.0 * atan2(sqrt(h), sqrt(1 - h))
        }

        private fun Double.pow2(): Double = this * this
    }
}
