package dev.midonav.core.util

/**
 * Semantic-ish version handling for MidoNav (software, maps, content, config).
 *
 * Supports "1", "1.2", "1.2.3" and an optional build/suffix "1.2.3-rc1".
 * Comparison is numeric component-by-component; a missing component is treated
 * as 0. A version with a suffix is considered LOWER than the same version
 * without a suffix (e.g. 1.0.0-rc1 < 1.0.0).
 */
data class Version(val major: Int, val minor: Int, val patch: Int, val suffix: String?) :
    Comparable<Version> {

    val name: String
        get() = buildString {
            append(major); append('.'); append(minor); append('.'); append(patch)
            if (!suffix.isNullOrBlank()) append('-').append(suffix)
        }

    override fun compareTo(other: Version): Int {
        major.compareTo(other.major).let { if (it != 0) return it }
        minor.compareTo(other.minor).let { if (it != 0) return it }
        patch.compareTo(other.patch).let { if (it != 0) return it }
        // No suffix beats a suffix.
        return when {
            suffix == null && other.suffix == null -> 0
            suffix == null -> 1
            other.suffix == null -> -1
            else -> suffix.compareTo(other.suffix)
        }
    }

    fun isNewerThan(other: Version): Boolean = this > other

    companion object {
        fun parse(raw: String): Version {
            val trimmed = raw.trim()
            val (core, suffix) = trimmed.split('-', limit = 2).let { it[0] to it.getOrNull(1) }
            val parts = core.split('.').map { it.toIntOrNull() ?: 0 }
            return Version(
                major = parts.getOrElse(0) { 0 },
                minor = parts.getOrElse(1) { 0 },
                patch = parts.getOrElse(2) { 0 },
                suffix = suffix?.takeIf { it.isNotBlank() },
            )
        }

        fun parseOrNull(raw: String?): Version? = runCatching { raw?.let { parse(it) } }.getOrNull()
    }
}
