package dev.midonav.search

import dev.midonav.core.model.LatLng
import dev.midonav.core.model.distanceTo
import kotlinx.serialization.Serializable
import java.text.Normalizer

/**
 * One searchable place (POI or address) from the offline region index
 * (places.json, produced by the data pipeline from OSM data).
 */
@Serializable
data class Place(
    val id: String,
    val name: String,
    val category: String,
    val lat: Double,
    val lon: Double,
    val street: String? = null,
    val houseNumber: String? = null,
    val city: String? = null,
    val postcode: String? = null,
    val operator: String? = null,
    val phone: String? = null,
    val website: String? = null,
    val openingHours: String? = null,
    /** Extra OSM-derived attributes, e.g. charge plugs/power for EV stations. */
    val tags: Map<String, String> = emptyMap(),
) {
    val position: LatLng get() = LatLng(lat, lon)

    val displayAddress: String
        get() = listOfNotNull(
            street?.let { if (houseNumber != null) "$it $houseNumber" else it },
            listOfNotNull(postcode, city).joinToString(" ").ifBlank { null },
        ).joinToString(", ")

    /**
     * Full label for destination displays: keeps house number and city that
     * online geocoders (Photon) carry outside [name] (which is often just the
     * street name) without duplicating the street when the address repeats it.
     */
    val fullLabel: String
        get() = when {
            displayAddress.isBlank() -> name
            name.isBlank() -> displayAddress
            displayAddress.startsWith(name) -> displayAddress
            else -> "$name — $displayAddress"
        }
}

/** Category ids used by the offline index and the search UI chips. */
object PlaceCategory {
    const val FUEL = "fuel"
    const val PARKING = "parking"
    const val RESTAURANT = "restaurant"
    const val CAFE = "cafe"
    const val HOSPITAL = "hospital"
    const val PHARMACY = "pharmacy"
    const val HOTEL = "hotel"
    const val CHARGING = "charging_station"
    const val STATION = "station"
    const val AIRPORT = "airport"
    const val ATTRACTION = "attraction"
    const val SHOP = "shop"
    const val ADDRESS = "address"
    const val PLACE = "place"

    val all: List<String> = listOf(
        FUEL, PARKING, CHARGING, RESTAURANT, CAFE, HOSPITAL, PHARMACY,
        HOTEL, STATION, AIRPORT, ATTRACTION, SHOP, ADDRESS, PLACE,
    )
}

data class SearchHit(
    val place: Place,
    val score: Int,
    val distanceMeters: Double?,
    val source: String, // "offline" | "online"
)

/**
 * In-memory full-text index over a region's places. Token-prefix matching on
 * diacritic-folded text, so "cafe" finds "Café" and "munchen" finds "München".
 * Runs entirely on-device; thousands of places per millisecond on commodity
 * hardware because the index is pre-tokenized at load time.
 */
class OfflinePlaceIndex(private val places: List<Place>) {

    private data class Indexed(val place: Place, val nameTokens: List<String>, val haystack: List<String>)

    private val indexed: List<Indexed> = places.map { place ->
        val nameTokens = tokenize(place.name)
        val haystack = tokenize(
            listOfNotNull(
                place.name, place.street, place.houseNumber, place.city,
                place.postcode, place.operator, place.category,
            ).joinToString(" "),
        )
        Indexed(place, nameTokens, haystack)
    }

    val size: Int get() = places.size

    fun search(
        query: String,
        near: LatLng? = null,
        category: String? = null,
        radiusMeters: Double? = null,
        limit: Int = 50,
    ): List<SearchHit> {
        val queryTokens = tokenize(query)
        val hits = mutableListOf<SearchHit>()
        for (entry in indexed) {
            val place = entry.place
            if (category != null && place.category != category) continue
            val distance = near?.let { place.position.distanceTo(it) }
            if (radiusMeters != null && distance != null && distance > radiusMeters) continue

            val score = score(entry, queryTokens)
            if (score <= 0) continue
            hits.add(SearchHit(place, score, distance, "offline"))
        }
        return hits.sortedWith(
            compareByDescending<SearchHit> { it.score }
                .thenBy { it.distanceMeters ?: Double.POSITIVE_INFINITY },
        ).take(limit)
    }

    /** Places of one category near a point (e.g. chargers along a route). */
    fun nearby(category: String, near: LatLng, radiusMeters: Double, limit: Int = 20): List<Place> =
        places.filter { it.category == category }
            .map { it to it.position.distanceTo(near) }
            .filter { it.second <= radiusMeters }
            .sortedBy { it.second }
            .take(limit)
            .map { it.first }

    private fun score(entry: Indexed, queryTokens: List<String>): Int {
        if (queryTokens.isEmpty()) return if (entry.nameTokens.isNotEmpty()) 1 else 0
        var total = 0
        for (token in queryTokens) {
            val nameMatch = entry.nameTokens.any { it == token || it.startsWith(token) }
            val anyMatch = entry.haystack.any { it == token || it.startsWith(token) || it.contains(token) }
            total += when {
                nameMatch && entry.nameTokens.firstOrNull() == token -> 100
                nameMatch -> 80
                anyMatch -> 40
                else -> return 0 // AND semantics: every query token must hit
            }
        }
        return total
    }

    companion object {
        fun tokenize(text: String): List<String> =
            normalize(text).split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }

        fun normalize(text: String): String {
            var folded = text.lowercase()
                .replace("ß", "ss").replace("æ", "ae").replace("œ", "oe").replace("ø", "o").replace("đ", "d")
            val decomposed = Normalizer.normalize(folded, Normalizer.Form.NFD)
            folded = decomposed.replace(Regex("\\p{Mn}+"), "")
            return folded
        }
    }
}
