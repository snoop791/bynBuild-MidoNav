package dev.midonav

import android.app.Application
import dev.midonav.updates.UpdateScheduler
import org.maplibre.android.MapLibre

/**
 * Process entry point. Initializes the map engine once (required before any
 * MapView exists) and schedules the periodic background update check.
 * No server, no analytics, no account — everything stays on-device.
 */
class MidoNavApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        MapLibre.getInstance(this)
        UpdateScheduler.schedulePeriodic(this)
    }
}
