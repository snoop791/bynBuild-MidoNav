package dev.midonav.offline

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/**
 * Voluntary user reports via the public OpenStreetMap Notes API
 * (https://wiki.openstreetmap.org/wiki/Notes). A note is a *report*, not a
 * confirmed fact — OSM volunteer mappers review notes before any map change.
 * No account is required and nothing is sent anywhere else.
 */
class OsmNotesReporter(private val http: OkHttpClient) {

    sealed interface Result {
        data class Sent(val noteId: Long) : Result
        data class Rejected(val reason: String) : Result
        data class Failed(val message: String) : Result
    }

    suspend fun fileReport(lat: Double, lon: Double, text: String): Result = withContext(Dispatchers.IO) {
        // Plausibility checks before anything leaves the device.
        if (lat !in -90.0..90.0 || lon !in -180.0..180.0) {
            return@withContext Result.Rejected("Invalid coordinates")
        }
        val trimmed = text.trim()
        if (trimmed.length < 10) return@withContext Result.Rejected("Please describe the problem in a few words (min. 10 characters)")
        if (trimmed.length > 500) return@withContext Result.Rejected("Report is too long (max. 500 characters)")

        val body = FormBody.Builder()
            .add("lat", lat.toString())
            .add("lon", lon.toString())
            .add("text", "[MidoNav ${"report"}] $trimmed")
            .build()
        val request = Request.Builder()
            .url("https://api.openstreetmap.org/api/0.6/notes.json")
            .post(body)
            .header("User-Agent", "MidoNav-Android")
            .build()
        runCatching {
            http.newCall(request).execute().use { response ->
                val payload = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext Result.Failed("OSM notes server answered HTTP ${response.code}")
                }
                val id = JSONObject(payload).optJSONObject("properties")?.optLong("id", -1L) ?: -1L
                if (id > 0) Result.Sent(id) else Result.Failed("Unexpected server response")
            }
        }.getOrElse { Result.Failed(it.message ?: "Network error") }
    }
}
