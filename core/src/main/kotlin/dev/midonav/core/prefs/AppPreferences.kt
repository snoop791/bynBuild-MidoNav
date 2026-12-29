package dev.midonav.core.prefs

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.midonav.core.locale.AppLanguage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "midonav_prefs")

/**
 * User-facing settings backed by Jetpack DataStore (encrypted variant available
 * for the sensitive subset). No account, no server: everything is local.
 *
 * The interface is implemented here and can be faked in tests.
 */
class AppPreferences(private val context: Context) {

    object Keys {
        val UI_LANGUAGE = stringPreferencesKey("ui_language")
        val VOICE_LANGUAGE = stringPreferencesKey("voice_language")
        val NIGHT_MODE = stringPreferencesKey("night_mode") // auto|day|night
        val PREFERRED_MODE = stringPreferencesKey("preferred_mode") // car|bike|foot|...
        val AVOID_TOLLS = booleanPreferencesKey("avoid_tolls")
        val AVOID_HIGHWAYS = booleanPreferencesKey("avoid_highways")
        val AVOID_FERRIES = booleanPreferencesKey("avoid_ferries")
        val VOICE_ENABLED = booleanPreferencesKey("voice_enabled")
        val VOICE_VOLUME = intPreferencesKey("voice_volume") // 0..100
        val DOWNLOAD_ON_MOBILE = booleanPreferencesKey("download_on_mobile")
        val ONLINE_SEARCH = booleanPreferencesKey("online_search")
        val AUTO_UPDATE_MAPS = booleanPreferencesKey("auto_update_maps")
        val AUTO_UPDATE_CONTENT = booleanPreferencesKey("auto_update_content")
        val AUTO_UPDATE_SOFTWARE = booleanPreferencesKey("auto_update_software")
        val UPDATE_CHANNEL = stringPreferencesKey("update_channel") // store|direct
        val LAST_UPDATE_CHECK = longPreferencesKey("last_update_check")
        val MAP_STYLE = stringPreferencesKey("map_style")
        val DISTANCE_UNIT = stringPreferencesKey("distance_unit") // metric|imperial
        val WRONG_WAY_WARNING = booleanPreferencesKey("wrong_way_warning")
    }

    val uiLanguage: Flow<AppLanguage> = context.dataStore.data
        .map { AppLanguage.fromCode(it[Keys.UI_LANGUAGE]) }

    val voiceLanguage: Flow<AppLanguage> = context.dataStore.data
        .map { AppLanguage.fromCode(it[Keys.VOICE_LANGUAGE]) ?: AppLanguage.EN }

    val nightMode: Flow<String> = context.dataStore.data.map { it[Keys.NIGHT_MODE] ?: "auto" }
    val preferredMode: Flow<String> = context.dataStore.data.map { it[Keys.PREFERRED_MODE] ?: "car" }
    val avoidTolls: Flow<Boolean> = context.dataStore.data.map { it[Keys.AVOID_TOLLS] ?: false }
    val avoidHighways: Flow<Boolean> = context.dataStore.data.map { it[Keys.AVOID_HIGHWAYS] ?: false }
    val avoidFerries: Flow<Boolean> = context.dataStore.data.map { it[Keys.AVOID_FERRIES] ?: false }
    val voiceEnabled: Flow<Boolean> = context.dataStore.data.map { it[Keys.VOICE_ENABLED] ?: true }
    val voiceVolume: Flow<Int> = context.dataStore.data.map { it[Keys.VOICE_VOLUME] ?: 80 }
    val downloadOnMobile: Flow<Boolean> = context.dataStore.data.map { it[Keys.DOWNLOAD_ON_MOBILE] ?: false }
    /** Online geocoding fallback (Photon). Offline search always works without it. */
    val onlineSearch: Flow<Boolean> = context.dataStore.data.map { it[Keys.ONLINE_SEARCH] ?: true }
    val autoUpdateMaps: Flow<Boolean> = context.dataStore.data.map { it[Keys.AUTO_UPDATE_MAPS] ?: true }
    val autoUpdateContent: Flow<Boolean> = context.dataStore.data.map { it[Keys.AUTO_UPDATE_CONTENT] ?: true }
    val autoUpdateSoftware: Flow<Boolean> = context.dataStore.data.map { it[Keys.AUTO_UPDATE_SOFTWARE] ?: true }
    val updateChannel: Flow<String> = context.dataStore.data.map { it[Keys.UPDATE_CHANNEL] ?: "store" }
    val lastUpdateCheck: Flow<Long> = context.dataStore.data.map { it[Keys.LAST_UPDATE_CHECK] ?: 0L }
    val mapStyle: Flow<String> = context.dataStore.data.map { it[Keys.MAP_STYLE] ?: "default" }
    val distanceUnit: Flow<String> = context.dataStore.data.map { it[Keys.DISTANCE_UNIT] ?: "metric" }
    val wrongWayWarning: Flow<Boolean> = context.dataStore.data.map { it[Keys.WRONG_WAY_WARNING] ?: false }

    suspend fun setUiLanguage(lang: AppLanguage) = context.dataStore.edit { it[Keys.UI_LANGUAGE] = lang.code }
    suspend fun setVoiceLanguage(lang: AppLanguage) = context.dataStore.edit { it[Keys.VOICE_LANGUAGE] = lang.code }
    suspend fun setNightMode(mode: String) = context.dataStore.edit { it[Keys.NIGHT_MODE] = mode }
    suspend fun setPreferredMode(mode: String) = context.dataStore.edit { it[Keys.PREFERRED_MODE] = mode }
    suspend fun setAvoidTolls(v: Boolean) = context.dataStore.edit { it[Keys.AVOID_TOLLS] = v }
    suspend fun setAvoidHighways(v: Boolean) = context.dataStore.edit { it[Keys.AVOID_HIGHWAYS] = v }
    suspend fun setAvoidFerries(v: Boolean) = context.dataStore.edit { it[Keys.AVOID_FERRIES] = v }
    suspend fun setVoiceEnabled(v: Boolean) = context.dataStore.edit { it[Keys.VOICE_ENABLED] = v }
    suspend fun setVoiceVolume(v: Int) = context.dataStore.edit { it[Keys.VOICE_VOLUME] = v.coerceIn(0, 100) }
    suspend fun setDownloadOnMobile(v: Boolean) = context.dataStore.edit { it[Keys.DOWNLOAD_ON_MOBILE] = v }
    suspend fun setOnlineSearch(v: Boolean) = context.dataStore.edit { it[Keys.ONLINE_SEARCH] = v }
    suspend fun setAutoUpdateMaps(v: Boolean) = context.dataStore.edit { it[Keys.AUTO_UPDATE_MAPS] = v }
    suspend fun setAutoUpdateContent(v: Boolean) = context.dataStore.edit { it[Keys.AUTO_UPDATE_CONTENT] = v }
    suspend fun setAutoUpdateSoftware(v: Boolean) = context.dataStore.edit { it[Keys.AUTO_UPDATE_SOFTWARE] = v }
    suspend fun setUpdateChannel(channel: String) = context.dataStore.edit { it[Keys.UPDATE_CHANNEL] = channel }
    suspend fun setLastUpdateCheck(ts: Long) = context.dataStore.edit { it[Keys.LAST_UPDATE_CHECK] = ts }
    suspend fun setMapStyle(style: String) = context.dataStore.edit { it[Keys.MAP_STYLE] = style }
    suspend fun setDistanceUnit(unit: String) = context.dataStore.edit { it[Keys.DISTANCE_UNIT] = unit }
    suspend fun setWrongWayWarning(v: Boolean) = context.dataStore.edit { it[Keys.WRONG_WAY_WARNING] = v }

    /** Restores every preference to its factory default. */
    suspend fun resetAll() = context.dataStore.edit { it.clear() }
}
