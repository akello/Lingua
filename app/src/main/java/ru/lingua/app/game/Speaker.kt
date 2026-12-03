package ru.lingua.app.game

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/**
 * Произносит английские слова встроенным в Android синтезатором речи.
 * Доступность английского голоса зависит от настроек устройства.
 */
class Speaker(context: Context) {

    /** null — ещё не знаем, true — готов говорить, false — английский голос недоступен. */
    private val _isReady = MutableStateFlow<Boolean?>(null)
    val isReady: StateFlow<Boolean?> = _isReady.asStateFlow()

    private val mainHandler = Handler(Looper.getMainLooper())
    private val engine = TextToSpeech(context.applicationContext) { status ->
        // Колбэк может сработать до того, как конструктор вернёт экземпляр TextToSpeech.
        mainHandler.post { configure(status) }
    }

    private fun configure(status: Int) {
        val result = if (status == TextToSpeech.SUCCESS) {
            engine.setLanguage(Locale.US)
        } else {
            TextToSpeech.LANG_NOT_SUPPORTED
        }
        val available = result >= TextToSpeech.LANG_AVAILABLE
        if (available) engine.setSpeechRate(0.9f)
        _isReady.value = available
    }

    /** Произносит несколько слов подряд, например обе половины пары. */
    fun speakAll(vararg texts: String, wholePhrase: Boolean = false) {
        if (_isReady.value != true) return
        var first = true
        for (text in texts) {
            val word = (if (wholePhrase) text else text.substringBefore(",")).trim()
            if (word.isEmpty()) continue
            val mode = if (first) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            engine.speak(word, mode, null, word)
            first = false
        }
    }

    /** Произносит слово. Если переводов несколько («key, clue»), читает первый. */
    fun speak(text: String, wholePhrase: Boolean = false) = speakAll(text, wholePhrase = wholePhrase)
}
