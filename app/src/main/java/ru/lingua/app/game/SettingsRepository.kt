package ru.lingua.app.game

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Скорость падения карточки в игре «Корзины».
 * seconds — сколько секунд летит первая пара раунда; дальше пары немного ускоряются.
 */
enum class FallSpeed(val title: String, val seconds: Float) {
    Slow("Медленно", 8f),
    Normal("Обычно", 6f),
    Fast("Быстро", 4f),
}

/** Настройки приложения: звук и скорость игры. */
class SettingsRepository(context: Context) {

    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private val _soundEnabled = MutableStateFlow(prefs.getBoolean(KEY_SOUND, true))
    val soundEnabled: StateFlow<Boolean> = _soundEnabled.asStateFlow()

    private val _fallSpeed = MutableStateFlow(readFallSpeed())
    val fallSpeed: StateFlow<FallSpeed> = _fallSpeed.asStateFlow()

    fun setSoundEnabled(enabled: Boolean) {
        _soundEnabled.value = enabled
        prefs.edit().putBoolean(KEY_SOUND, enabled).apply()
    }

    fun setFallSpeed(speed: FallSpeed) {
        _fallSpeed.value = speed
        prefs.edit().putString(KEY_FALL_SPEED, speed.name).apply()
    }

    private fun readFallSpeed(): FallSpeed {
        val saved = prefs.getString(KEY_FALL_SPEED, null) ?: return FallSpeed.Normal
        return FallSpeed.entries.find { it.name == saved } ?: FallSpeed.Normal
    }

    private companion object {
        const val KEY_SOUND = "sound_enabled"
        const val KEY_FALL_SPEED = "fall_speed"
    }
}
