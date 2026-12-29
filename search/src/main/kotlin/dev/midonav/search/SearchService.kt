package dev.midonav.search

import dev.midonav.core.model.LatLng
import dev.midonav.core.model.distanceTo
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.GET
import retrofit2.http.Query

/**
 * Online fallback geocoder: the public Photon instance (Komoot), an
 * OpenStreetMap-based geocoder. Used only when the user is online *and* the
 * offline index has no good hit (or online search is enabled). MidoNav
 * navigation never depends on it.
 */
interface PhotonApi {
    @GET("api/")
    suspend fun search(
        @Query("q") query: String,
        @Query("lat") lat: Double? = null,
        @Query("lon") lon: Double? = null,
        @Query("limit") limit: Int = 20,
        @Query("lang") lang: String? = null,
    ): PhotonResponse
}

@Serializable
data class PhotonResponse(val features: List<PhotonFeature> = emptyList())

@Serializable
data class PhotonFeature(
    val geometry: PhotonGeometry? = null,
    val properties: PhotonProperties = PhotonProperties(),
)

@Serializable
data class PhotonGeometry(val coordinates: List<Double> = emptyList())

@Serializable
data class PhotonProperties(
    val name: String? = null,
    val street: String? = null,
    val housenumber: String? = null,
    val city: String? = null,
    val postcode: String? = null,
    val country: String? = null,
    val type: String? = null,
    val osm_key: String? = null,
    val osm_value: String? = null,
    val osm_id: Long? = null,
)

object PhotonFactory {
    const val BASE_URL = "https://photon.komoot.io/"

    fun create(http: OkHttpClient): PhotonApi {
        val json = Json { ignoreUnknownKeys = true }
        return Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(http)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(PhotonApi::class.java)
    }
}

/**
 * Offline-first search: always queries the downloaded region index; merges
 * Photon results when online search is enabled. Results are de-duplicated
 * (same place within 100 m with a matching folded name).
 */
class SearchService(
    private val offlineIndex: () -> OfflinePlaceIndex?,
    private val photonApi: PhotonApi?,
    private val nominatimApi: NominatimApi? = null,
) {
    suspend fun search(
        query: String,
        near: LatLng? = null,
        category: String? = null,
        radiusMeters: Double? = null,
        onlineEnabled: Boolean = false,
        lang: String? = null,
        limit: Int = 50,
    ): List<SearchHit> {
        val offline = offlineIndex()?.search(query, near, category, radiusMeters, limit)
            ?: emptyList()
        val api = photonApi
        if (!onlineEnabled || api == null || query.isBlank()) return offline

        var online = runCatching {
            api.search(query, near?.latitude, near?.longitude, 20, lang)
                .features.mapNotNull { it.toPlace() }
                .filter { category == null || it.category == category || category == PlaceCategory.PLACE }
                .map { place ->
                    SearchHit(place, 10, near?.let { place.position.distanceTo(it) }, "online")
                }
        }.getOrDefault(emptyList())

        // Photon is unreachable from some networks and misses plain address
        // queries; never return "no results" while online for that reason.
        if (online.isEmpty() && nominatimApi != null) {
            online = runCatching { searchNominatim(query, near, lang, category) }
                .getOrDefault(emptyList())
        }

        val merged = offline.toMutableList()
        for (hit in online) {
            val duplicate = merged.any { existing ->
                existing.place.position.distanceTo(hit.place.position) < 100.0 &&
                    OfflinePlaceIndex.normalize(existing.place.name) == OfflinePlaceIndex.normalize(hit.place.name)
            }
            if (!duplicate) merged.add(hit)
        }
        return merged
            .sortedWith(
                compareByDescending<SearchHit> { it.score }
                    .thenBy { it.distanceMeters ?: Double.POSITIVE_INFINITY },
            )
            .take(limit)
    }

    private suspend fun searchNominatim(
        query: String,
        near: LatLng?,
        lang: String?,
        category: String?,
    ): List<SearchHit> {
        val api = nominatimApi ?: return emptyList()
        fun mapHits(places: List<NominatimPlace>): List<SearchHit> =
            places.mapNotNull { it.toPlace() }
                .filter { category == null || it.category == category || category == PlaceCategory.PLACE }
                .map { place ->
                    SearchHit(place, 10, near?.let { place.position.distanceTo(it) }, "online")
                }
        if (near != null) {
            // Prefer results near the user ("Hauptstr 48" exists everywhere);
            // fall back to unbounded search when the box has nothing.
            val viewbox = "${near.longitude - 0.7},${near.latitude - 0.5}," +
                "${near.longitude + 0.7},${near.latitude + 0.5}"
            val local = mapHits(api.search(query, lang = lang, viewbox = viewbox, bounded = 1))
            if (local.isNotEmpty()) return local
        }
        return mapHits(api.search(query, lang = lang))
    }

    private fun PhotonFeature.toPlace(): Place? {
        val coords = geometry?.coordinates ?: return null
        val lon = coords.getOrNull(0) ?: return null
        val lat = coords.getOrNull(1) ?: return null
        val name = properties.name ?: properties.street ?: return null
        return Place(
            id = "photon:${properties.osm_id ?: name.hashCode()}",
            name = name,
            category = properties.osm_value ?: properties.type ?: PlaceCategory.PLACE,
            lat = lat, lon = lon,
            street = properties.street,
            houseNumber = properties.housenumber,
            city = properties.city,
            postcode = properties.postcode,
        )
    }
}
