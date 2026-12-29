package dev.midonav.settings

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.midonav.core.locale.AppLanguage
import dev.midonav.core.prefs.AppPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.profileStore by preferencesDataStore(name = "midonav_profiles")

/**
 * A named local profile: preferred mode, route avoids, voice, map style and
 * update behavior — applied to [AppPreferences] when activated. No account
 * is involved; profiles live in this app's private DataStore only.
 */
@Serializable
data class NavigationProfile(
    val id: String,
    val name: String,
    val mode: String = "car",
    val avoidTolls: Boolean = false,
    val avoidHighways: Boolean = false,
    val avoidFerries: Boolean = false,
    val voiceEnabled: Boolean = true,
    val voiceLanguage: String = "en",
    val uiLanguage: String = "en",
    val mapStyle: String = "default",
    val nightMode: String = "auto",
    val downloadOnMobile: Boolean = false,
    /** Vehicle details shown/edited in the vehicle-profile screens. */
    val fuelType: String = "Benzin",
    val rangeKm: Int = 0,
    val emissionClass: String = "",
    val firstRegistration: Int = 0,
    val maxSpeedKmh: Int = 0,
)

class ProfileManager(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true }

    private object Keys {
        val PROFILES_JSON = stringPreferencesKey("profiles_json")
        val ACTIVE_PROFILE_ID = stringPreferencesKey("active_profile_id")
    }

    val profiles: Flow<List<NavigationProfile>> = context.profileStore.data.map { prefs ->
        val raw = prefs[Keys.PROFILES_JSON] ?: return@map defaultProfiles()
        runCatching { json.decodeFromString<List<NavigationProfile>>(raw) }
            .getOrDefault(defaultProfiles())
            .ifEmpty { defaultProfiles() }
    }

    val activeProfileId: Flow<String?> = context.profileStore.data.map { it[Keys.ACTIVE_PROFILE_ID] }

    suspend fun save(profile: NavigationProfile) {
        val current = profiles.first().toMutableList()
        val existingIndex = current.indexOfFirst { it.id == profile.id }
        if (existingIndex >= 0) current[existingIndex] = profile else current.add(profile)
        context.profileStore.edit { it[Keys.PROFILES_JSON] = json.encodeToString(current) }
    }

    suspend fun delete(id: String) {
        val remaining = profiles.first().filterNot { it.id == id }
        context.profileStore.edit { prefs ->
            prefs[Keys.PROFILES_JSON] = json.encodeToString(remaining)
            if (prefs[Keys.ACTIVE_PROFILE_ID] == id) prefs.remove(Keys.ACTIVE_PROFILE_ID)
        }
    }

    /** Applies a profile to the global app preferences. */
    suspend fun apply(profile: NavigationProfile) {
        val prefs = AppPreferences(context)
        prefs.setPreferredMode(profile.mode)
        prefs.setAvoidTolls(profile.avoidTolls)
        prefs.setAvoidHighways(profile.avoidHighways)
        prefs.setAvoidFerries(profile.avoidFerries)
        prefs.setVoiceEnabled(profile.voiceEnabled)
        prefs.setVoiceLanguage(AppLanguage.fromCode(profile.voiceLanguage))
        prefs.setUiLanguage(AppLanguage.fromCode(profile.uiLanguage))
        prefs.setMapStyle(profile.mapStyle)
        prefs.setNightMode(profile.nightMode)
        prefs.setDownloadOnMobile(profile.downloadOnMobile)
        context.profileStore.edit { it[Keys.ACTIVE_PROFILE_ID] = profile.id }
    }

    /** Captures the current global settings as a profile snapshot. */
    suspend fun snapshot(name: String): NavigationProfile {
        val prefs = AppPreferences(context)
        return NavigationProfile(
            id = "profile-${System.currentTimeMillis()}",
            name = name,
            mode = prefs.preferredMode.first(),
            avoidTolls = prefs.avoidTolls.first(),
            avoidHighways = prefs.avoidHighways.first(),
            avoidFerries = prefs.avoidFerries.first(),
            voiceEnabled = prefs.voiceEnabled.first(),
            voiceLanguage = prefs.voiceLanguage.first().code,
            uiLanguage = prefs.uiLanguage.first().code,
            mapStyle = prefs.mapStyle.first(),
            nightMode = prefs.nightMode.first(),
            downloadOnMobile = prefs.downloadOnMobile.first(),
        )
    }

    private fun defaultProfiles(): List<NavigationProfile> = listOf(
        NavigationProfile(id = "default-car", name = "Auto", mode = "car"),
        NavigationProfile(
            id = "default-eco", name = "Eco", mode = "car",
            avoidHighways = true, avoidTolls = true,
        ),
        NavigationProfile(
            id = "default-bike", name = "Fahrrad", mode = "bike",
            voiceEnabled = true,
        ),
        NavigationProfile(
            id = "default-foot", name = "Zu Fuß", mode = "foot",
            voiceEnabled = false,
        ),
    )
}
