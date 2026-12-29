package dev.midonav.search

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.GET
import retrofit2.http.Headers
import retrofit2.http.Query

/**
 * Second online geocoder: the public Nominatim instance (OpenStreetMap).
 *
 * Photon (Komoot) is tried first, but it is unreachable from some networks
 * and returns nothing for many plain address queries — in that case the
 * search must not come back empty while the user is online. Nominatim is
 * the reliable fallback. The descriptive User-Agent is required by the
 * Nominatim usage policy.
 */
interface NominatimApi {
    @Headers("User-Agent: MidoNav/1.1.0 (Android; https://github.com/snoop791/bynBuild-MidoNav)")
    @GET("search")
    suspend fun search(
        @Query("q") query: String,
        @Query("format") format: String = "jsonv2",
        @Query("limit") limit: Int = 12,
        @Query("addressdetails") addressDetails: Int = 1,
        @Query("accept-language") lang: String? = null,
        @Query("viewbox") viewbox: String? = null,
        @Query("bounded") bounded: Int? = null,
    ): List<NominatimPlace>
}

@Serializable
data class NominatimPlace(
    @SerialName("place_id") val placeId: Long = 0,
    val lat: String = "",
    val lon: String = "",
    @SerialName("class") val clazz: String = "",
    val type: String = "",
    val name: String = "",
    @SerialName("display_name") val displayName: String = "",
    val address: NominatimAddress? = null,
)

@Serializable
data class NominatimAddress(
    val road: String? = null,
    @SerialName("house_number") val houseNumber: String? = null,
    val postcode: String? = null,
    val city: String? = null,
    val town: String? = null,
    val village: String? = null,
    val municipality: String? = null,
    val county: String? = null,
)

object NominatimFactory {
    const val BASE_URL = "https://nominatim.openstreetmap.org/"

    fun create(http: OkHttpClient): NominatimApi {
        val json = Json { ignoreUnknownKeys = true }
        return Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(http)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(NominatimApi::class.java)
    }
}

internal fun NominatimPlace.toPlace(): Place? {
    val lat = lat.toDoubleOrNull() ?: return null
    val lon = lon.toDoubleOrNull() ?: return null
    val addr = address
    val street = addr?.road
    val houseNumber = addr?.houseNumber
    val city = addr?.city ?: addr?.town ?: addr?.village ?: addr?.municipality ?: addr?.county
    val resolvedName = name.ifBlank {
        when {
            street != null && houseNumber != null -> "$street $houseNumber"
            street != null -> street
            else -> displayName.substringBefore(",").trim()
        }
    }
    if (resolvedName.isBlank()) return null
    return Place(
        id = "nominatim:$placeId",
        name = resolvedName,
        category = nominatimCategory(),
        lat = lat,
        lon = lon,
        street = street,
        houseNumber = houseNumber,
        city = city,
        postcode = addr?.postcode,
    )
}

private fun NominatimPlace.nominatimCategory(): String = when (clazz) {
    "amenity" -> when (type) {
        "fuel" -> PlaceCategory.FUEL
        "parking" -> PlaceCategory.PARKING
        "restaurant", "fast_food" -> PlaceCategory.RESTAURANT
        "cafe" -> PlaceCategory.CAFE
        "hospital" -> PlaceCategory.HOSPITAL
        "pharmacy" -> PlaceCategory.PHARMACY
        "charging_station" -> PlaceCategory.CHARGING
        else -> PlaceCategory.PLACE
    }
    "tourism" -> if (type == "hotel") PlaceCategory.HOTEL else PlaceCategory.PLACE
    "railway" -> if (type == "station") PlaceCategory.STATION else PlaceCategory.PLACE
    "aeroway" -> PlaceCategory.AIRPORT
    "shop" -> PlaceCategory.SHOP
    "highway", "building", "place" -> PlaceCategory.ADDRESS
    else -> PlaceCategory.PLACE
}
