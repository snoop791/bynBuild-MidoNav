package dev.midonav.ui

import dev.midonav.core.locale.AppLanguage

/**
 * Bilingual (German/English) UI strings for the redesigned screens.
 * German is the primary language of the current user base; every other
 * language falls back to English for these labels, while navigation voice
 * guidance remains fully localized in all 13 bundled languages.
 */
fun l(lang: AppLanguage, de: String, en: String): String =
    if (lang == AppLanguage.DE) de else en

/** Human-readable byte size, e.g. "1,2 GB" / "340 MB". */
fun formatBytes(bytes: Long): String {
    if (bytes < 0) return "0 B"
    val kb = 1024.0
    val value = when {
        bytes >= (1024 * 1024 * 1024) -> String.format(java.util.Locale.getDefault(), "%.1f GB", bytes / (kb * kb * kb))
        bytes >= (1024 * 1024) -> String.format(java.util.Locale.getDefault(), "%.0f MB", bytes / (kb * kb))
        bytes >= 1024 -> String.format(java.util.Locale.getDefault(), "%.0f KB", bytes / kb)
        else -> "$bytes B"
    }
    return value
}

/** Thousands-separated integer for tile counts / distances. */
fun formatCount(value: Int): String =
    String.format(java.util.Locale.getDefault(), "%,d", value)
