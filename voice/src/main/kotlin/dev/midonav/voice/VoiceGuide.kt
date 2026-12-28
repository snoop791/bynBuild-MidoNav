package dev.midonav.voice

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import dev.midonav.core.locale.AppLanguage
import dev.midonav.routing.instructions.Instruction
import dev.midonav.routing.instructions.InstructionLocalizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale

/**
 * Offline voice guidance on top of Android TextToSpeech.
 *
 * The phrase templates come from the routing module ([InstructionLocalizer],
 * 13 bundled languages incl. Arabic); the actual speech synthesis is done by
 * the on-device TTS engine, so announcements work with no network and no
 * server. If a TTS voice for the selected language is not installed, the
 * engine falls back to English and [ready] still reports success — the app
 * stays usable with visual guidance in that case (documented behavior).
 */
class VoiceGuide(private val context: Context) {

    private var tts: TextToSpeech? = null

    private val _ready = MutableStateFlow(false)
    /** True once a TTS engine is initialized on the device. */
    val ready: StateFlow<Boolean> = _ready

    /** 0..100, applied per utterance via KEY_PARAM_VOLUME. */
    var volumePercent: Int = 80
        set(value) {
            field = value.coerceIn(0, 100)
        }

    private var utteranceCounter = 0

    /**
     * Initializes TTS. Must be called from the main thread (as Android
     * requires for TextToSpeech construction).
     */
    fun init(language: AppLanguage, onDone: ((Boolean) -> Unit)? = null) {
        if (tts != null) {
            applyLanguage(language)
            onDone?.invoke(_ready.value)
            return
        }
        tts = TextToSpeech(context.applicationContext) { status ->
            val ok = status == TextToSpeech.SUCCESS
            if (ok) applyLanguage(language)
            _ready.value = ok
            onDone?.invoke(ok)
        }
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) = Unit
            override fun onDone(id: String?) = Unit
            @Deprecated("errorCode overload matches platform signature")
            override fun onError(id: String?) = Unit
        })
    }

    private fun applyLanguage(language: AppLanguage) {
        val engine = tts ?: return
        val locale = when (language) {
            AppLanguage.ZH -> Locale.forLanguageTag("zh-CN")
            AppLanguage.JA -> Locale.JAPAN
            AppLanguage.AR -> Locale.forLanguageTag("ar")
            else -> Locale.forLanguageTag(language.code)
        }
        val result = engine.setLanguage(locale)
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            engine.setLanguage(Locale.ENGLISH)
        }
    }

    /** Speaks a routing instruction, prefixed with the distance when far ahead. */
    fun speakInstruction(instruction: Instruction, language: AppLanguage, distanceAheadMeters: Double?) {
        val engine = tts ?: return
        if (!_ready.value) return
        applyLanguage(language)
        val phrase = InstructionLocalizer.localize(instruction, language)
        val text = if (distanceAheadMeters != null && distanceAheadMeters >= 30.0) {
            val dist = InstructionLocalizer.formatDistance(distanceAheadMeters, language)
            "${distancePrefix(language, dist)} $phrase"
        } else {
            phrase
        }
        speakNow(engine, text, flush = true)
    }

    /** Speaks a free-form localized alert (e.g. "recalculating", "arrived"). */
    fun speak(text: String, language: AppLanguage) {
        val engine = tts ?: return
        if (!_ready.value) return
        applyLanguage(language)
        speakNow(engine, text, flush = false)
    }

    private fun speakNow(engine: TextToSpeech, text: String, flush: Boolean) {
        if (text.isBlank()) return
        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, volumePercent / 100f)
            putFloat(TextToSpeech.Engine.KEY_PARAM_STREAM, volumePercent / 100f)
        }
        engine.speak(
            text,
            if (flush) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD,
            params,
            "midonav-${utteranceCounter++}",
        )
    }

    fun localizeAlert(alert: Alert, language: AppLanguage): String = alertPhrases[language.code]?.get(alert.key) ?: alertPhrases["en"]!!.getValue(alert.key)

    enum class Alert(val key: String) {
        RECALCULATING("recalculating"),
        ARRIVED("arrived"),
        GPS_WEAK("gps_weak"),
    }

    fun shutdown() {
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
        _ready.value = false
    }

    private fun distancePrefix(language: AppLanguage, dist: String): String =
        DISTANCE_PREFIX[language.code]?.replace("{dist}", dist) ?: "In $dist:"

    companion object {
        private val DISTANCE_PREFIX: Map<String, String> = mapOf(
            "de" to "In {dist}:", "en" to "In {dist}:", "fr" to "Dans {dist}:",
            "es" to "En {dist}:", "it" to "Tra {dist}:", "nl" to "Over {dist}:",
            "pt" to "Em {dist}:", "tr" to "{dist} sonra:", "pl" to "Za {dist}:",
            "ru" to "Через {dist}:", "ar" to "بعد {dist}:", "zh" to "{dist}后：",
            "ja" to "{dist}先：",
        )

        private val alertPhrases: Map<String, Map<String, String>> = mapOf(
            "de" to mapOf("recalculating" to "Route wird neu berechnet", "arrived" to "Sie haben Ihr Ziel erreicht", "gps_weak" to "GPS-Empfang schwach"),
            "en" to mapOf("recalculating" to "Recalculating route", "arrived" to "You have arrived at your destination", "gps_weak" to "GPS signal weak"),
            "fr" to mapOf("recalculating" to "Recalcul de l'itinéraire", "arrived" to "Vous êtes arrivé à destination", "gps_weak" to "Signal GPS faible"),
            "es" to mapOf("recalculating" to "Recalculando la ruta", "arrived" to "Ha llegado a su destino", "gps_weak" to "Señal GPS débil"),
            "it" to mapOf("recalculating" to "Ricalcolo del percorso", "arrived" to "Sei arrivato a destinazione", "gps_weak" to "Segnale GPS debole"),
            "nl" to mapOf("recalculating" to "Route wordt opnieuw berekend", "arrived" to "U heeft uw bestemming bereikt", "gps_weak" to "GPS-signaal zwak"),
            "pt" to mapOf("recalculating" to "Recalculando a rota", "arrived" to "Você chegou ao destino", "gps_weak" to "Sinal GPS fraco"),
            "tr" to mapOf("recalculating" to "Rota yeniden hesaplanıyor", "arrived" to "Varış noktanıza ulaştınız", "gps_weak" to "GPS sinyali zayıf"),
            "pl" to mapOf("recalculating" to "Przeliczanie trasy", "arrived" to "Dotarłeś do celu", "gps_weak" to "Słaby sygnał GPS"),
            "ru" to mapOf("recalculating" to "Перестроение маршрута", "arrived" to "Вы прибыли к месту назначения", "gps_weak" to "Слабый сигнал GPS"),
            "ar" to mapOf("recalculating" to "إعادة حساب المسار", "arrived" to "لقد وصلت إلى وجهتك", "gps_weak" to "إشارة GPS ضعيفة"),
            "zh" to mapOf("recalculating" to "正在重新计算路线", "arrived" to "您已到达目的地", "gps_weak" to "GPS信号较弱"),
            "ja" to mapOf("recalculating" to "ルートを再計算します", "arrived" to "目的地に到着しました", "gps_weak" to "GPS信号が弱い"),
        )
    }
}
