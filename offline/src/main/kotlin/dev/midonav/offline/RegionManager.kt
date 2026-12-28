package dev.midonav.offline

import android.content.Context
import android.os.StatFs
import dev.midonav.core.network.DownloadClient
import dev.midonav.core.network.DownloadProgress
import dev.midonav.core.security.Hashing
import dev.midonav.core.security.SignatureVerifier
import dev.midonav.core.security.checksumMatches
import dev.midonav.storage.InstalledRegion
import dev.midonav.storage.RegionDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipInputStream

/** Metadata of an installed region pack (stored in <region>/installed-meta.json). */
data class PackMeta(
    val regionId: String,
    val version: String,
    val dataDate: String,
    val sha256: String,
    val sizeBytes: Long,
    val tilesFileName: String?,
    val minLat: Double,
    val minLon: Double,
    val maxLat: Double,
    val maxLon: Double,
) {
    fun contains(lat: Double, lon: Double): Boolean =
        lat in minLat..maxLat && lon in minLon..maxLon

    val area: Double get() = (maxLat - minLat) * (maxLon - minLon)
}

/**
 * Downloads, verifies and atomically installs offline region packs.
 *
 * Safety properties:
 *  - resumable downloads (HTTP Range via [DownloadClient]),
 *  - SHA-256 verification of the pack file before anything is installed,
 *  - optional RSA signature verification with the public key bundled in the
 *    APK assets (never a network-fetched key),
 *  - zip-slip protection, required-file validation,
 *  - atomic directory swap: a failed update keeps the previous version
 *    intact (rollback), and the Room row is only updated after success.
 */
class RegionManager(
    private val context: Context,
    private val downloadClient: DownloadClient,
    private val regionDao: RegionDao,
) {
    val regionsRoot: File = File(context.filesDir, "regions").apply { mkdirs() }

    fun regionDir(id: String): File = File(regionsRoot, id)
    fun isInstalled(id: String): Boolean = File(regionDir(id), INSTALLED_META).isFile

    fun installedMeta(id: String): PackMeta? {
        val metaFile = File(regionDir(id), INSTALLED_META)
        if (!metaFile.isFile) return null
        return runCatching {
            val o = JSONObject(metaFile.readText())
            PackMeta(
                regionId = o.getString("regionId"),
                version = o.getString("version"),
                dataDate = o.optString("dataDate", ""),
                sha256 = o.optString("sha256", ""),
                sizeBytes = o.optLong("sizeBytes", 0L),
                tilesFileName = o.optString("tilesFileName", "").ifBlank { null },
                minLat = o.getDouble("minLat"), minLon = o.getDouble("minLon"),
                maxLat = o.getDouble("maxLat"), maxLon = o.getDouble("maxLon"),
            )
        }.getOrNull()
    }

    fun installedMetas(): List<PackMeta> =
        regionsRoot.listFiles().orEmpty().mapNotNull { dir -> if (dir.isDirectory) installedMeta(dir.name) else null }

    /** Smallest installed region covering the point (most specific wins). */
    fun regionFor(lat: Double, lon: Double): PackMeta? =
        installedMetas().filter { it.contains(lat, lon) }.minByOrNull { it.area }

    fun graphFile(regionId: String): File? =
        File(regionDir(regionId), "graph.json").takeIf { it.isFile }

    fun placesFile(regionId: String): File? =
        File(regionDir(regionId), "places.json").takeIf { it.isFile }

    fun tilesFile(regionId: String): File? {
        val meta = installedMeta(regionId)
        val preferred = meta?.tilesFileName?.let { File(regionDir(regionId), it) }
        if (preferred != null && preferred.isFile) return preferred
        return listOf("tiles.mbtiles", "tiles.pmtiles").map { File(regionDir(regionId), it) }.firstOrNull { it.isFile }
    }

    fun totalInstalledBytes(): Long =
        regionsRoot.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    fun freeBytes(): Long = runCatching {
        val stat = StatFs(context.filesDir.path)
        stat.availableBytes
    }.getOrDefault(0L)

    /**
     * Downloads the pack for [entry] (resumable), verifies it and installs it
     * atomically. Emits progress; a [DownloadProgress.Done] means the region
     * is live on disk and recorded in Room.
     */
    fun downloadRegion(
        entry: RegionCatalogEntry,
        baseUrl: String = RegionCatalog.DEFAULT_PACK_BASE_URL,
    ): Flow<DownloadProgress> = flow {
        val target = partFile(entry)
        downloadClient.download(entry.packUrl(baseUrl), target, entry.sha256).collect { progress ->
            when (progress) {
                is DownloadProgress.Running -> emit(progress)
                is DownloadProgress.Failed -> emit(progress)
                is DownloadProgress.Done -> {
                    installPackZip(target, entry)
                    emit(DownloadProgress.Done(regionDir(entry.id), target.length()))
                }
            }
        }
    }.flowOn(Dispatchers.IO)

    private fun partFile(entry: RegionCatalogEntry): File {
        val dir = File(context.cacheDir, "packs").apply { mkdirs() }
        return File(dir, "${entry.id}-${entry.version}.zip.part")
    }

    /** Verifies and installs a downloaded pack zip. Throws on any problem. */
    suspend fun installPackZip(zip: File, entry: RegionCatalogEntry): PackMeta = withContext(Dispatchers.IO) {
        require(zip.isFile && zip.length() > 0) { "pack file missing or empty" }
        val sha = Hashing.sha256(zip)
        entry.sha256?.let { expected ->
            require(checksumMatches(expected, sha)) { "pack SHA-256 mismatch" }
        }
        verifySignature(zip, entry)

        val staging = File(regionsRoot, "${entry.id}.staging")
        staging.deleteRecursively()
        staging.mkdirs()
        unzipInto(zip, staging)

        // Required pack contents (see PIPELINE.md). Fail before touching live data.
        require(File(staging, "graph.json").isFile) { "pack has no graph.json" }
        require(File(staging, "places.json").isFile) { "pack has no places.json" }
        val tiles = listOf("tiles.mbtiles", "tiles.pmtiles").map { File(staging, it) }.firstOrNull { it.isFile }
        require(tiles != null) { "pack has no tiles.mbtiles/tiles.pmtiles" }

        val packMeta = readPackMeta(staging, entry)
        val meta = PackMeta(
            regionId = entry.id,
            version = entry.version,
            dataDate = entry.dataDate,
            sha256 = sha,
            sizeBytes = zip.length(),
            tilesFileName = tiles.name,
            minLat = packMeta?.optDouble("minLat", entry.minLat) ?: entry.minLat,
            minLon = packMeta?.optDouble("minLon", entry.minLon) ?: entry.minLon,
            maxLat = packMeta?.optDouble("maxLat", entry.maxLat) ?: entry.maxLat,
            maxLon = packMeta?.optDouble("maxLon", entry.maxLon) ?: entry.maxLon,
        )
        File(staging, INSTALLED_META).writeText(
            JSONObject()
                .put("regionId", meta.regionId).put("version", meta.version)
                .put("dataDate", meta.dataDate).put("sha256", meta.sha256)
                .put("sizeBytes", meta.sizeBytes).put("tilesFileName", meta.tilesFileName)
                .put("minLat", meta.minLat).put("minLon", meta.minLon)
                .put("maxLat", meta.maxLat).put("maxLon", meta.maxLon)
                .toString(),
        )

        // Atomic swap with rollback to the previous working version.
        val live = regionDir(entry.id)
        val backup = File(regionsRoot, "${entry.id}.backup")
        backup.deleteRecursively()
        val hadPrevious = live.exists()
        try {
            if (hadPrevious) check(live.renameTo(backup)) { "could not stash previous region" }
            check(staging.renameTo(live)) { "could not activate new region" }
            backup.deleteRecursively()
        } catch (t: Throwable) {
            if (hadPrevious && backup.exists() && !live.exists()) backup.renameTo(live)
            staging.deleteRecursively()
            throw t
        }

        regionDao.upsert(
            InstalledRegion(
                regionId = entry.id, name = entry.name, version = entry.version,
                dataDate = entry.dataDate, packSha256 = sha, sizeBytes = zip.length(),
            ),
        )
        meta
    }

    suspend fun deleteRegion(id: String) {
        withContext(Dispatchers.IO) { regionDir(id).deleteRecursively() }
        regionDao.delete(id)
    }

    private fun verifySignature(zip: File, entry: RegionCatalogEntry) {
        val signature = entry.signatureBase64 ?: return // checksum-only packs are allowed
        val pem = runCatching {
            context.assets.open("update_public_key.pem").bufferedReader().readText()
        }.getOrElse {
            throw IllegalStateException("pack is signed but the bundled update key is missing")
        }
        val verifier = SignatureVerifier(SignatureVerifier.fromPem(pem))
        zip.inputStream().use { stream ->
            require(verifier.verify(stream, signature)) { "pack signature verification failed" }
        }
    }

    private fun readPackMeta(dir: File, entry: RegionCatalogEntry): JSONObject? {
        val file = File(dir, "meta.json")
        if (!file.isFile) return null
        return runCatching { JSONObject(file.readText()) }.getOrNull()
            ?: error("invalid meta.json in pack ${entry.id}")
    }

    private fun unzipInto(zip: File, destDir: File) {
        val destCanonical = destDir.canonicalPath
        ZipInputStream(zip.inputStream()).use { zis ->
            var entry = zis.nextEntry
            val buffer = ByteArray(64 * 1024)
            while (entry != null) {
                val outFile = File(destDir, entry.name)
                require(outFile.canonicalPath.startsWith(destCanonical)) { "unsafe zip entry: ${entry.name}" }
                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    FileOutputStream(outFile).use { out ->
                        var read: Int
                        while (zis.read(buffer).also { read = it } != -1) out.write(buffer, 0, read)
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
    }

    companion object {
        const val INSTALLED_META = "installed-meta.json"
    }
}
