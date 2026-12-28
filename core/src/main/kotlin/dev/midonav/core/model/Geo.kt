package dev.midonav.core.model

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A geographic coordinate in WGS-84 decimal degrees.
 */
data class LatLng(
    val latitude: Double,
    val longitude: Double,
) : java.io.Serializable {
    init {
        require(latitude in -90.0..90.0) { "latitude out of range: $latitude" }
        require(longitude in -180.0..180.0) { "longitude out of range: $longitude" }
    }

    companion object {
        val ZERO = LatLng(0.0, 0.0)
    }
}

/**
 * An axis-aligned geographic bounding box.
 */
data class BoundingBox(
    val minLat: Double,
    val minLon: Double,
    val maxLat: Double,
    val maxLon: Double,
) {
    init {
        require(minLat <= maxLat) { "minLat > maxLat" }
        require(minLon <= maxLon) { "minLon > maxLon" }
    }

    fun contains(p: LatLng): Boolean =
        p.latitude in minLat..maxLat && p.longitude in minLon..maxLon

    val center: LatLng
        get() = LatLng((minLat + maxLat) / 2.0, (minLon + maxLon) / 2.0)

    companion object {
        fun fromPoints(points: Iterable<LatLng>): BoundingBox {
            var minLat = Double.POSITIVE_INFINITY
            var minLon = Double.POSITIVE_INFINITY
            var maxLat = Double.NEGATIVE_INFINITY
            var maxLon = Double.NEGATIVE_INFINITY
            for (p in points) {
                if (p.latitude < minLat) minLat = p.latitude
                if (p.longitude < minLon) minLon = p.longitude
                if (p.latitude > maxLat) maxLat = p.latitude
                if (p.longitude > maxLon) maxLon = p.longitude
            }
            require(minLat != Double.POSITIVE_INFINITY) { "no points" }
            return BoundingBox(minLat, minLon, maxLat, maxLon)
        }
    }
}

/**
 * Great-circle distance between two coordinates, in meters (Haversine formula).
 * Accurate enough for routing and distance display on a phone.
 */
fun LatLng.distanceTo(other: LatLng): Double {
    val r = 6_371_000.0 // Earth radius in meters
    val dLat = Math.toRadians(other.latitude - latitude)
    val dLon = Math.toRadians(other.longitude - longitude)
    val a = sin(dLat / 2).pow(2.0) +
        cos(Math.toRadians(latitude)) * cos(Math.toRadians(other.latitude)) *
        sin(dLon / 2).pow(2.0)
    val c = 2 * atan2(sqrt(a), sqrt(1 - a))
    return r * c
}

/**
 * Initial bearing from this point to [other], in degrees (0 = north, clockwise).
 */
fun LatLng.bearingTo(other: LatLng): Double {
    val lat1 = Math.toRadians(latitude)
    val lat2 = Math.toRadians(other.latitude)
    val dLon = Math.toRadians(other.longitude - longitude)
    val y = sin(dLon) * cos(lat2)
    val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLon)
    return (Math.toDegrees(atan2(y, x)) + 360.0) % 360.0
}

/**
 * Linear interpolation between two coordinates. [t] in [0,1].
 */
fun LatLng.lerp(other: LatLng, t: Double): LatLng =
    LatLng(
        latitude + (other.latitude - latitude) * t,
        longitude + (other.longitude - longitude) * t,
    )
