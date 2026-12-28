package dev.midonav.routing.model

import dev.midonav.core.model.LatLng

/** Road hierarchy used for cost & access decisions. */
enum class RoadClass {
    MOTORWAY, TRUNK, PRIMARY, SECONDARY, TERTIARY,
    RESIDENTIAL, SERVICE, TRACK, PATH, LIVING_STREET,
    PEDESTRIAN, UNCLASSIFIED,
}

/** Vehicle modes MidoNav routes for. */
enum class VehicleType { CAR, MOTORCYCLE, BICYCLE, FOOT, HIKING, TRANSIT }

/** Turn / manouver restriction applied at a junction node. */
enum class TurnRestrictionType { NO_LEFT, NO_RIGHT, NO_STRAIGHT, NO_U_TURN, ONLY_STRAIGHT }

data class GraphNode(
    val id: Long,
    val lat: Double,
    val lon: Double,
    /** True when this junction is a roundabout (drives "Kreisverkehr" announcements). */
    val roundabout: Boolean = false,
) {
    val position: LatLng get() = LatLng(lat, lon)
}

/**
 * A directed road segment. For bidirectional roads [oneway] is false and the
 * graph builder adds both travel directions.
 */
data class GraphEdge(
    val id: Long,
    val from: Long,
    val to: Long,
    val distanceMeters: Double,
    val roadClass: RoadClass,
    val maxSpeedKmh: Double, // 0 = unknown -> profile default used
    val oneway: Boolean,
    val access: Set<VehicleType>,
    val toll: Boolean,
    val ferry: Boolean,
    val names: Map<String, String> = emptyMap(),
) {
    fun name(lang: String): String? = names[lang] ?: names.values.firstOrNull()
}

/**
 * Immutable routing graph. Built once per region from imported OSM data and
 * held in memory for instant (offline) re-routing.
 */
class RoadGraph(
    val nodes: Map<Long, GraphNode>,
    val edges: Map<Long, GraphEdge>,
    /** adjacency: nodeId -> outgoing edge references (target, edge). */
    val adjacency: Map<Long, List<EdgeRef>>,
    /** turn restrictions keyed by node where they apply. */
    val restrictions: Map<Long, List<TurnRestriction>>,
) {
    data class EdgeRef(val edge: GraphEdge, val target: Long, val forward: Boolean = true)

    data class TurnRestriction(
        val at: Long,
        val fromEdge: Long,
        val toEdge: Long,
        val type: TurnRestrictionType,
    )
}

/**
 * Per-vehicle cost model. The router multiplies raw travel time by the
 * penalties the user toggled (avoid highways / tolls / ferries).
 */
data class VehicleProfile(
    val type: VehicleType,
    /** Allowed road classes for this vehicle. */
    val allowed: Set<RoadClass>,
    /** Default speed (km/h) per class when OSM maxspeed is missing. */
    val defaultSpeedKmh: Map<RoadClass, Double>,
    val avoidHighways: Boolean = false,
    val avoidTolls: Boolean = false,
    val avoidFerries: Boolean = false,
    val highwayPenalty: Double = 1.4,
    val tollPenalty: Double = 1.5,
    val ferryPenalty: Double = 5.0,
) {
    fun canTraverse(edge: GraphEdge): Boolean =
        edge.access.contains(type) && allowed.contains(edge.roadClass)

    /** Raw travel time in seconds for [edge], before any user penalties. */
    fun travelSeconds(edge: GraphEdge): Double {
        val speed = if (edge.maxSpeedKmh > 0) edge.maxSpeedKmh else defaultSpeedKmh[edge.roadClass] ?: 30.0
        return edge.distanceMeters / (speed / 3.6)
    }

    /** Effective cost (in seconds-equivalent weight) of traversing [edge]. */
    fun cost(edge: GraphEdge): Double {
        val seconds = travelSeconds(edge)
        var penalty = 1.0
        if (avoidHighways && edge.roadClass in HIGHWAY_CLASSES) penalty *= highwayPenalty
        if (avoidTolls && edge.toll) penalty *= tollPenalty
        if (avoidFerries && edge.ferry) penalty *= ferryPenalty
        return seconds * penalty
    }

    companion object {
        private val HIGHWAY_CLASSES = setOf(RoadClass.MOTORWAY, RoadClass.TRUNK)

        fun forVehicle(
            type: VehicleType,
            avoidHighways: Boolean = false,
            avoidTolls: Boolean = false,
            avoidFerries: Boolean = false,
        ): VehicleProfile = when (type) {
            VehicleType.CAR -> VehicleProfile(
                type,
                setOf(
                    RoadClass.MOTORWAY, RoadClass.TRUNK, RoadClass.PRIMARY, RoadClass.SECONDARY,
                    RoadClass.TERTIARY, RoadClass.RESIDENTIAL, RoadClass.SERVICE,
                    RoadClass.LIVING_STREET, RoadClass.UNCLASSIFIED,
                ),
                mapOf(
                    RoadClass.MOTORWAY to 110.0, RoadClass.TRUNK to 90.0, RoadClass.PRIMARY to 70.0,
                    RoadClass.SECONDARY to 50.0, RoadClass.TERTIARY to 40.0,
                    RoadClass.RESIDENTIAL to 30.0, RoadClass.SERVICE to 20.0,
                    RoadClass.LIVING_STREET to 15.0, RoadClass.UNCLASSIFIED to 50.0,
                ),
                avoidHighways, avoidTolls, avoidFerries,
            )
            VehicleType.MOTORCYCLE -> VehicleProfile(
                type,
                setOf(
                    RoadClass.MOTORWAY, RoadClass.TRUNK, RoadClass.PRIMARY, RoadClass.SECONDARY,
                    RoadClass.TERTIARY, RoadClass.RESIDENTIAL, RoadClass.SERVICE,
                    RoadClass.LIVING_STREET, RoadClass.UNCLASSIFIED,
                ),
                mapOf(
                    RoadClass.MOTORWAY to 110.0, RoadClass.TRUNK to 90.0, RoadClass.PRIMARY to 70.0,
                    RoadClass.SECONDARY to 50.0, RoadClass.TERTIARY to 40.0,
                    RoadClass.RESIDENTIAL to 30.0, RoadClass.SERVICE to 20.0,
                    RoadClass.LIVING_STREET to 15.0, RoadClass.UNCLASSIFIED to 50.0,
                ),
                avoidHighways, avoidTolls, avoidFerries,
            )
            VehicleType.BICYCLE -> VehicleProfile(
                type,
                setOf(
                    RoadClass.PRIMARY, RoadClass.SECONDARY, RoadClass.TERTIARY,
                    RoadClass.RESIDENTIAL, RoadClass.SERVICE, RoadClass.LIVING_STREET,
                    RoadClass.UNCLASSIFIED, RoadClass.PATH, RoadClass.TRACK,
                ),
                mapOf(
                    RoadClass.PRIMARY to 25.0, RoadClass.SECONDARY to 22.0, RoadClass.TERTIARY to 20.0,
                    RoadClass.RESIDENTIAL to 18.0, RoadClass.SERVICE to 15.0,
                    RoadClass.LIVING_STREET to 15.0, RoadClass.UNCLASSIFIED to 20.0,
                    RoadClass.PATH to 16.0, RoadClass.TRACK to 14.0,
                ),
                avoidHighways, avoidTolls, avoidFerries,
            )
            VehicleType.FOOT, VehicleType.HIKING -> VehicleProfile(
                type,
                setOf(
                    RoadClass.RESIDENTIAL, RoadClass.SERVICE, RoadClass.LIVING_STREET,
                    RoadClass.UNCLASSIFIED, RoadClass.PATH, RoadClass.TRACK,
                    RoadClass.PEDESTRIAN, RoadClass.TERTIARY,
                ),
                mapOf(
                    RoadClass.RESIDENTIAL to 5.0, RoadClass.SERVICE to 4.5,
                    RoadClass.LIVING_STREET to 4.5, RoadClass.UNCLASSIFIED to 5.0,
                    RoadClass.PATH to 4.8, RoadClass.TRACK to 4.0,
                    RoadClass.PEDESTRIAN to 4.5, RoadClass.TERTIARY to 5.0,
                ),
                avoidHighways, avoidTolls, avoidFerries,
            )
            VehicleType.TRANSIT -> VehicleProfile(
                type,
                setOf(
                    RoadClass.MOTORWAY, RoadClass.TRUNK, RoadClass.PRIMARY, RoadClass.SECONDARY,
                    RoadClass.TERTIARY, RoadClass.RESIDENTIAL, RoadClass.UNCLASSIFIED,
                ),
                mapOf(
                    RoadClass.MOTORWAY to 80.0, RoadClass.TRUNK to 70.0, RoadClass.PRIMARY to 55.0,
                    RoadClass.SECONDARY to 45.0, RoadClass.TERTIARY to 35.0,
                    RoadClass.RESIDENTIAL to 30.0, RoadClass.UNCLASSIFIED to 50.0,
                ),
                avoidHighways, avoidTolls, avoidFerries,
            )
        }
    }
}
