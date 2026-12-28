package dev.midonav.core.network

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.ResponseBody
import dev.midonav.core.security.Hashing
import dev.midonav.core.security.checksumMatches
import java.io.File
import java.io.RandomAccessFile
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Abstraction over the two network needs of MidoNav:
 *  1. JSON metadata (update catalogs, region manifests, Photon search).
 *  2. Large resumable binary downloads (map regions, APKs) with progress.
 *
 * No server of our own is involved: these clients only talk to the public,
 * license-compliant data sources configured in [dev.midonav.offline.RegionProvider]
 * and the (optional) self-hosted update channel referenced by the user's
 * update settings.
 */
interface DownloadClient {
    /**
     * Download [url] to [target], resuming from [target] if it already exists
     * and the server supports HTTP Range. Emits progress in [0f,1f].
     * Honors cancellation.
     */
    fun download(url: String, target: File, expectedSha256: String? = null): Flow<DownloadProgress>

    /** HEAD-style size probe; returns bytes or null if unknown. */
    suspend fun probeSize(url: String): Long?
}

sealed interface DownloadProgress {
    data class Running(val fraction: Float, val bytesDownloaded: Long, val totalBytes: Long?) : DownloadProgress
    data class Done(val file: File, val bytes: Long) : DownloadProgress
    data class Failed(val error: Throwable) : DownloadProgress
}

class OkHttpDownloadClient(
    private val http: OkHttpClient,
) : DownloadClient {

    override fun download(url: String, target: File, expectedSha256: String?): Flow<DownloadProgress> = flow {
        // Probe total size first.
        val total = probeSize(url)
        val startOffset = if (target.exists()) target.length() else 0L
        val request = Request.Builder().url(url).apply {
            if (startOffset > 0 && total != null && startOffset < total) {
                header("Range", "bytes=$startOffset-")
            }
        }.build()

        val call = http.newCall(request)
        val response = call.execute()
        if (!response.isSuccessful) {
            emit(DownloadProgress.Failed(RuntimeException("HTTP ${response.code} for $url")))
            return@flow
        }
        val body: ResponseBody = response.body ?: run {
            emit(DownloadProgress.Failed(RuntimeException("empty body for $url")))
            return@flow
        }

        // Server may ignore Range and send 200 with full content from 0.
        val serverSupportsRange = response.header("Content-Range") != null || response.code == 206
        val effectiveOffset = if (serverSupportsRange) startOffset else 0L
        if (!serverSupportsRange && target.exists()) target.delete()

        target.parentFile?.mkdirs()
        RandomAccessFile(target, "rw").use { raf ->
            raf.seek(effectiveOffset)
            val source = body.source()
            var downloaded = effectiveOffset
            val buffer = okio.Buffer()
            while (true) {
                val read = source.read(buffer, 8192L)
                if (read == -1L) break
                if (!call.isCanceled()) {
                    val chunk = buffer.readByteArray()
                    raf.write(chunk)
                    downloaded += chunk.size
                    emit(
                        DownloadProgress.Running(
                            fraction = if (total != null && total > 0) (downloaded.toFloat() / total) else 0f,
                            bytesDownloaded = downloaded,
                            totalBytes = total,
                        ),
                    )
                } else {
                    break
                }
            }
        }
        body.close()
        if (expectedSha256 != null && !checksumMatches(expectedSha256, Hashing.sha256(target))) {
            emit(DownloadProgress.Failed(RuntimeException("SHA-256 mismatch for $url")))
            return@flow
        }
        emit(DownloadProgress.Done(target, target.length()))
    }

    override suspend fun probeSize(url: String): Long? = suspendCancellableCoroutine { cont ->
        val request = Request.Builder().url(url).head().build()
        val call = http.newCall(request)
        cont.invokeOnCancellation { call.cancel() }
        try {
            call.execute().use { resp ->
                if (!resp.isSuccessful) {
                    cont.resume(null)
                    return@use
                }
                val len = resp.header("Content-Length")?.toLongOrNull()
                cont.resume(len)
            }
        } catch (e: Throwable) {
            cont.resumeWithException(e)
        }
    }
}
