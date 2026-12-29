package dev.midonav.navigation

import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import dev.midonav.core.model.LatLng
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** One GPS fix, normalized across providers. */
data class LocationFix(
    val position: LatLng,
    val speedMps: Double?,
    val bearingDeg: Double?,
    /** Horizontal accuracy radius in meters (smaller is better). */
    val accuracyMeters: Float?,
    val timeMillis: Long,
    val provider: String?,
)

/**
 * Location source based on the platform [LocationManager] with GPS and
 * network providers — deliberately no Google Play Services dependency, so
 * navigation works on any Android device fully offline.
 */
class GpsLocationProvider(context: Context) {

    private val locationManager =
        context.applicationContext.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    fun lastKnown(): LocationFix? {
        for (provider in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
            val loc = runCatching { locationManager.getLastKnownLocation(provider) }.getOrNull()
            if (loc != null) return loc.toFix()
        }
        return null
    }

    fun flow(): Flow<LocationFix> = callbackFlow {
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                trySend(location.toFix())
            }
        }
        // Request both providers unconditionally: pre-filtering by
        // isProviderEnabled meant that if GPS was off (or permission not yet
        // granted) at collection start, no listener was ever registered and
        // the flow stayed silent forever — even after the user enabled GPS
        // or granted permission. The system simply delivers fixes once the
        // provider is on and permission exists.
        val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
        for (provider in providers) {
            runCatching {
                locationManager.requestLocationUpdates(
                    provider,
                    500L, // min time between fixes (ms)
                    1f,   // min distance (m)
                    listener,
                    Looper.getMainLooper(),
                )
            }
        }
        awaitClose { runCatching { locationManager.removeUpdates(listener) } }
    }

    private fun Location.toFix(): LocationFix = LocationFix(
        position = LatLng(latitude, longitude),
        speedMps = if (hasSpeed()) speed.toDouble() else null,
        bearingDeg = if (hasBearing()) bearing.toDouble() else null,
        accuracyMeters = if (hasAccuracy()) accuracy else null,
        timeMillis = time,
        provider = provider,
    )
}
