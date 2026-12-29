package dev.midonav.updates

import android.content.Context
import dev.midonav.core.util.Version
import dev.midonav.offline.RegionCatalogEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/** A newer signed APK available on the direct-update channel. */
data class SoftwareUpdate(
    val versionName: String,
    val apkUrl: String,
    val sha256: String?,
    val sizeBytes: Long?,
    val changelog: String,
)

/** Remote region catalog (publisher-filled; supersedes the bundled catalog). */
@Serializable
data class RemoteCatalog(
    val catalogVersion: Int = 1,
    val generatedAt: String = "",
    val entries: List<RegionCatalogEntry> = emptyList(),
)

/**
 * Checks the four update domains from section 5 of the spec:
 * software (GitHub Releases), maps/content/config (remote region catalog).
 * Everything is fetched over HTTPS from public static hosting; MidoNav runs
 * no update server of its own. Downloads are verified (SHA-256, and an RSA
 * signature when the catalog provides one) before anything is installed,
 * and Android's installer confirmation is never bypassed.
 */
class UpdateChecker(
    private val context: Context,
    private val http: OkHttpClient,
) {
    private val json = Json { ignoreUnknownKeys = true }

    fun currentVersionName(): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0.0.0"
    }.getOrDefault("0.0.0")

    /** Latest signed APK from the project's GitHub Releases (direct channel). */
    suspend fun checkSoftware(
        releaseApiUrl: String = RELEASE_API_URL,
    ): SoftwareUpdate? = withContext(Dispatchers.IO) {
        val payload = getString(releaseApiUrl) ?: return@withContext null
        val root = runCatching { JSONObject(payload) }.getOrNull() ?: return@withContext null
        val tag = root.optString("tag_name").removePrefix("v").trim()
        if (tag.isBlank()) return@withContext null
        val latest = Version.parse(tag)
        if (!latest.isNewerThan(Version.parse(currentVersionName()))) return@withContext null

        val assets = root.optJSONArray("assets") ?: return@withContext null
        var chosenUrl: String? = null
        var chosenSha: String? = null
        var chosenSize: Long? = null
        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            val name = asset.optString("name")
            if (!name.endsWith(".apk")) continue
            chosenUrl = asset.optString("browser_download_url")
            chosenSize = asset.optLong("size").takeIf { it > 0 }
            val digest = asset.optString("digest") // e.g. "sha256:ab12…"
            chosenSha = digest.substringAfter("sha256:", "").ifBlank { null }
            break
        }
        val url = chosenUrl ?: return@withContext null
        SoftwareUpdate(
            versionName = tag,
            apkUrl = url,
            sha256 = chosenSha,
            sizeBytes = chosenSize,
            changelog = root.optString("body", ""),
        )
    }

    /** Fetches the publisher-filled remote region catalog, if published. */
    suspend fun fetchRemoteCatalog(catalogUrl: String = CATALOG_URL): RemoteCatalog? =
        withContext(Dispatchers.IO) {
            val payload = getString(catalogUrl) ?: return@withContext null
            runCatching { json.decodeFromString<RemoteCatalog>(payload) }.getOrNull()
        }

    /** Installed regions whose catalog version is newer than the installed one. */
    fun pendingMapUpdates(
        catalog: List<RegionCatalogEntry>,
        installedVersions: Map<String, String>,
    ): List<RegionCatalogEntry> = catalog.filter { entry ->
        val installed = installedVersions[entry.id] ?: return@filter false
        Version.parse(entry.version).isNewerThan(Version.parse(installed))
    }

    private fun getString(url: String): String? {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "MidoNav-Android")
            .header("Accept", "application/vnd.github+json")
            .build()
        return http.newCall(request).execute().use { response ->
            if (response.isSuccessful) response.body?.string() else null
        }
    }

    companion object {
        /** Direct-APK channel: this project's GitHub Releases. */
        const val RELEASE_API_URL = "https://api.github.com/repos/snoop791/bynBuild-MidoNav/releases/latest"

        /** Publisher-filled catalog living next to the region packs. */
        const val CATALOG_URL =
            "https://github.com/snoop791/bynBuild-MidoNav/releases/download/catalog/catalog.json"
    }
}
