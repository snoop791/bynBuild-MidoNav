package dev.midonav.core.locale

import java.util.Locale

/**
 * Languages MidoNav ships UI + voice strings for. The navigation voice language
 * and the UI language are chosen independently by the user.
 *
 * Arabic is rendered fully right-to-left; the rest are LTR.
 */
enum class AppLanguage(
    val code: String,
    val displayName: String,
    val rtl: Boolean,
) {
    DE("de", "Deutsch", false),
    EN("en", "English", false),
    AR("ar", "العربية", true),
    FR("fr", "Français", false),
    ES("es", "Español", false),
    IT("it", "Italiano", false),
    TR("tr", "Türkçe", false),
    NL("nl", "Nederlands", false),
    PL("pl", "Polski", false),
    PT("pt", "Português", false),
    RU("ru", "Русский", false),
    ZH("zh", "中文", false),
    JA("ja", "日本語", false),
    ;

    companion object {
        fun fromCode(code: String?): AppLanguage =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) }
                // No stored choice yet: follow the device language (e.g. a
                // phone set to Deutsch starts with German UI) instead of
                // always falling back to English.
                ?: entries.firstOrNull { it.code.equals(Locale.getDefault().language, ignoreCase = true) }
                ?: EN

        val rtlCodes: Set<String> = entries.filter { it.rtl }.map { it.code }.toSet()
    }
}

fun Locale.toAppLanguage(): AppLanguage = AppLanguage.fromCode(language)
fun isRtl(code: String): Boolean = AppLanguage.rtlCodes.contains(code)
