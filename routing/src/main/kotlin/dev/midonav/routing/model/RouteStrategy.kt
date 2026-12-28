package dev.midonav.routing.model

/** How a route should be optimized. Mapped to a [VehicleProfile] + cost fn. */
enum class RouteStrategy {
    FASTEST,
    SHORTEST,
    AVOID_HIGHWAYS,
    AVOID_TOLLS,
    AVOID_FERRIES,
    ECO,
    ;

    fun toProfile(base: VehicleProfile): VehicleProfile = when (this) {
        AVOID_HIGHWAYS -> base.copy(avoidHighways = true)
        AVOID_TOLLS -> base.copy(avoidTolls = true)
        AVOID_FERRIES -> base.copy(avoidFerries = true)
        else -> base
    }

    /** Cost function used by [dev.midonav.routing.algorithm.Router]. */
    fun costOf(profile: VehicleProfile): (GraphEdge) -> Double = when (this) {
        SHORTEST, ECO -> { e -> e.distanceMeters * if (this == ECO && e.roadClass in setOf(RoadClass.MOTORWAY, RoadClass.TRUNK)) 1.1 else 1.0 }
        else -> profile::cost
    }
}
