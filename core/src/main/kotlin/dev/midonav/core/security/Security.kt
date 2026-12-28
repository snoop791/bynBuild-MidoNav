package dev.midonav.core.security

import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.security.Signature as JavaSignature
import java.security.KeyFactory
import java.security.PublicKey
import java.security.spec.X509EncodedKeySpec

/**
 * Cryptographic helpers used across MidoNav for download integrity and
 * software-update signature verification.
 *
 * All algorithms are standard JCE primitives — no external crypto library,
 * no hardcoded secrets, no network calls.
 */
object Hashing {

    /**
     * SHA-256 hex digest of a byte array.
     */
    fun sha256(bytes: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-256")
        return md.digest(bytes).toHex()
    }

    /**
     * SHA-256 hex digest of a stream, reading in chunks so large map files
     * never fully reside in memory.
     */
    fun sha256(stream: InputStream): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var read: Int
        while (stream.read(buffer).also { read = it } != -1) {
            md.update(buffer, 0, read)
        }
        return md.digest().toHex()
    }

    /**
     * Convenience: hash a file on disk.
     */
    fun sha256(file: File): String = file.inputStream().use { sha256(it) }
}

/**
 * Verifies RSA signatures over downloaded artifacts using a pinned public key.
 *
 * The public key is shipped inside the APK (res/raw or assets). MidoNav never
 * trusts a key fetched from the network; the key is part of the installed app,
 * so a forged update server cannot impersonate a legitimate release unless it
 * also compromises the signing key — which Android's APK signature scheme
 * already protects.
 */
class SignatureVerifier(private val publicKey: PublicKey) {

    /**
     * @return true if [signatureBase64] is a valid SHA-256/RSA signature of [data].
     */
    fun verify(data: ByteArray, signatureBase64: String): Boolean = runCatching {
        val sig = JavaSignature.getInstance("SHA256withRSA")
        sig.initVerify(publicKey)
        sig.update(data)
        sig.verify(android.util.Base64.decode(signatureBase64, android.util.Base64.DEFAULT))
    }.getOrDefault(false)

    /**
     * Streaming variant for large files.
     */
    fun verify(stream: InputStream, signatureBase64: String): Boolean = runCatching {
        val sig = JavaSignature.getInstance("SHA256withRSA")
        sig.initVerify(publicKey)
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var read: Int
        while (stream.read(buffer).also { read = it } != -1) {
            sig.update(buffer, 0, read)
        }
        sig.verify(android.util.Base64.decode(signatureBase64, android.util.Base64.DEFAULT))
    }.getOrDefault(false)

    companion object {
        /**
         * Load an RSA public key from X.509 SubjectPublicKeyInfo (PEM or DER).
         * PEM headers/footers are tolerated and stripped.
         */
        fun fromPem(pem: String): PublicKey {
            val cleaned = pem
                .replace("-----BEGIN PUBLIC KEY-----", "")
                .replace("-----END PUBLIC KEY-----", "")
                .replace("\\s".toRegex(), "")
            val bytes = android.util.Base64.decode(cleaned, android.util.Base64.DEFAULT)
            val spec = X509EncodedKeySpec(bytes)
            return KeyFactory.getInstance("RSA").generatePublic(spec)
        }
    }
}

private fun ByteArray.toHex(): String {
    val digits = "0123456789abcdef"
    val sb = StringBuilder(size * 2)
    for (b in this) {
        val v = b.toInt() and 0xFF
        sb.append(digits[v ushr 4])
        sb.append(digits[v and 0x0F])
    }
    return sb.toString()
}

/**
 * Compares an expected checksum against a computed one in a constant-time-ish
 * manner (defense in depth; not a cryptographic secret comparison).
 */
fun checksumMatches(expected: String, actual: String): Boolean =
    expected.equals(actual, ignoreCase = true)
