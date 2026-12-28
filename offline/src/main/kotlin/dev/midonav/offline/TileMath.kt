package dev.midonav.offline

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.tan

/** One XYZ slippy-map tile coordinate. */
data class TileCoord(val z: Int, val x: Int, val y: Int)

/**
 * Pure slippy-map tile mathematics used by the on-device offline pack
 * builder. No Android dependencies, so it is unit-testable on the JVM.
 *
 * A downloaded region is assembled tile by tile from the public OpenFreeMap
 * planet tileset (OpenMapTiles schema, OSM data) and stored locally as a
 * standard .mbtiles file (TMS tile rows, see [RegionManager]).
 */
object TileMath {

    const val MIN_ZOOM = 0
    const val MAX_SUPPORTED_ZOOM = 14

    /** Rough average bytes per street-level vector tile; only for estimates. */
    const val ESTIMATED_BYTES_PER_TILE: Long = 55_000L

    fun tileX(lon: Double, z: Int): Int {
        val n = 1 shl z
        val x = (lon + 180.0) / 360.0 * n
        return x.toInt().coerceIn(0, n - 1)
    }

    fun tileY(lat: Double, z: Int): Int {
        val n = 1 shl z
        val clamped = lat.coerceIn(-85.05112878, 85.05112878)
        val rad = clamped * PI / 180.0
        val y = (1.0 - ln(tan(rad) + 1.0 / cos(rad)) / PI) / 2.0 * n
        return y.toInt().coerceIn(0, n - 1)
    }

    /** TMS row for a XYZ tile (MBTiles stores rows flipped). */
    fun tmsRow(yXyz: Int, z: Int): Int = (1 shl z) - 1 - yXyz

    fun countInRange(minLat: Double, minLon: Double, maxLat: Double, maxLon: Double, z: Int): Int {
        val x1 = tileX(minLon, z)
        val x2 = tileX(maxLon, z)
        val y1 = tileY(maxLat, z)
        val y2 = tileY(minLat, z)
        return (x2 - x1 + 1) * (y2 - y1 + 1)
    }

    /** Total tiles for all zoom levels [MIN_ZOOM]..[maxZoom] over the bbox. */
    fun count(minLat: Double, minLon: Double, maxLat: Double, maxLon: Double, maxZoom: Int): Int {
        var total = 0
        for (z in MIN_ZOOM..maxZoom.coerceIn(MIN_ZOOM, MAX_SUPPORTED_ZOOM)) {
            total += countInRange(minLat, minLon, maxLat, maxLon, z)
        }
        return total
    }

    fun count(entry: RegionCatalogEntry, maxZoom: Int): Int =
        count(entry.minLat, entry.minLon, entry.maxLat, entry.maxLon, maxZoom)

    fun estimateBytes(tileCount: Int): Long = tileCount * ESTIMATED_BYTES_PER_TILE

    /**
     * Highest zoom whose cumulative tile count stays within [budgetTiles].
     * Keeps huge regions (e.g. a whole country) at a sane detail level.
     */
    fun suggestedMaxZoom(
        minLat: Double, minLon: Double, maxLat: Double, maxLon: Double,
        budgetTiles: Int = 4_500,
    ): Int {
        var best = MIN_ZOOM
        for (z in MIN_ZOOM..MAX_SUPPORTED_ZOOM) {
            if (count(minLat, minLon, maxLat, maxLon, z) <= budgetTiles) best = z
        }
        return best
    }

    fun suggestedMaxZoom(entry: RegionCatalogEntry, budgetTiles: Int = 4_500): Int =
        suggestedMaxZoom(entry.minLat, entry.minLon, entry.maxLat, entry.maxLon, budgetTiles)

    /** All tiles for zooms [MIN_ZOOM]..[maxZoom] inside the bbox, ordered by zoom. */
    fun tiles(minLat: Double, minLon: Double, maxLat: Double, maxLon: Double, maxZoom: Int): List<TileCoord> {
        val result = ArrayList<TileCoord>()
        for (z in MIN_ZOOM..maxZoom.coerceIn(MIN_ZOOM, MAX_SUPPORTED_ZOOM)) {
            val x1 = tileX(minLon, z)
            val x2 = tileX(maxLon, z)
            val y1 = tileY(maxLat, z)
            val y2 = tileY(minLat, z)
            for (y in y1..y2) {
                for (x in x1..x2) {
                    result.add(TileCoord(z, x, y))
                }
            }
        }
        return result
    }

    fun tiles(entry: RegionCatalogEntry, maxZoom: Int): List<TileCoord> =
        tiles(entry.minLat, entry.minLon, entry.maxLat, entry.maxLon, maxZoom)

    /** XYZ tile coordinate containing a lat/lon at zoom [z] (handy in tests/UI). */
    fun coordOf(lat: Double, lon: Double, z: Int): TileCoord =
        TileCoord(z, tileX(lon, z), tileY(lat, z))

    init {
        // Guard the 1 shl z math for the supported range at class load.
        require(2.0.pow(MAX_SUPPORTED_ZOOM) == 16384.0)
    }
}
