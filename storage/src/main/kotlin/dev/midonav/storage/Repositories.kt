package dev.midonav.storage

import dev.midonav.core.model.LatLng
import kotlinx.coroutines.flow.Flow

/** Favorites: user-curated places, fully offline. */
class FavoritesRepository(private val dao: FavoriteDao) {
    fun all(): Flow<List<FavoritePlace>> = dao.observeAll()

    suspend fun add(name: String, point: LatLng, category: String = "place", note: String = ""): Long =
        dao.insert(FavoritePlace(name = name, lat = point.latitude, lon = point.longitude, category = category, note = note))

    suspend fun remove(place: FavoritePlace) = dao.delete(place)
}

/** Search history with de-duplication by query text. */
class SearchHistoryRepository(private val dao: SearchHistoryDao) {
    fun recent(): Flow<List<SearchHistoryEntry>> = dao.observeRecent()

    suspend fun record(query: String, point: LatLng? = null) {
        if (query.isBlank()) return
        dao.deleteQuery(query)
        dao.insert(SearchHistoryEntry(query = query.trim(), lat = point?.latitude, lon = point?.longitude))
    }

    suspend fun clear() = dao.clearAll()
}

/** Saved multi-stop routes (waypoints encoded as "lat,lon;..."). */
class SavedRoutesRepository(private val dao: SavedRouteDao) {
    fun all(): Flow<List<SavedRoute>> = dao.observeAll()

    suspend fun save(name: String, mode: String, waypoints: List<LatLng>, distanceMeters: Double, durationSeconds: Double): Long =
        dao.insert(
            SavedRoute(
                name = name,
                mode = mode,
                waypoints = waypoints.joinToString(";") { "${it.latitude},${it.longitude}" },
                distanceMeters = distanceMeters,
                durationSeconds = durationSeconds,
            ),
        )

    suspend fun delete(route: SavedRoute) = dao.delete(route)

    companion object {
        fun decodeWaypoints(encoded: String): List<LatLng> =
            encoded.split(";").mapNotNull { token ->
                val parts = token.split(",")
                val lat = parts.getOrNull(0)?.toDoubleOrNull()
                val lon = parts.getOrNull(1)?.toDoubleOrNull()
                if (lat != null && lon != null) LatLng(lat, lon) else null
            }
    }
}

/** Local trip statistics. Nothing leaves the device. */
class TripRepository(private val dao: TripDao) {
    fun all(): Flow<List<TripRecord>> = dao.observeAll()
    fun totalDistance(): Flow<Double> = dao.observeTotalDistance()
    fun totalDuration(): Flow<Double> = dao.observeTotalDuration()
    fun count(): Flow<Int> = dao.observeCount()

    suspend fun record(startedAt: Long, endedAt: Long, distanceMeters: Double, mode: String) {
        dao.insert(
            TripRecord(
                startedAt = startedAt,
                endedAt = endedAt,
                distanceMeters = distanceMeters,
                durationSeconds = (endedAt - startedAt) / 1000.0,
                mode = mode,
            ),
        )
    }

    suspend fun clearAll() = dao.clearAll()
}

/** Deletes every personal data table (settings → "Delete personal data"). */
suspend fun clearAllPersonalData(db: MidoNavDatabase) {
    db.history().clearAll()
    db.trips().clearAll()
    db.favorites().clearAll()
    db.savedRoutes().clearAll()
    // Region installs are device data, not personal data, and stay untouched.
}
