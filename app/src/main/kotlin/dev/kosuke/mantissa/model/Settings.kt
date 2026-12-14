package dev.kosuke.mantissa.model

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import dev.kosuke.mantissa.core.AngleUnit

/**
 * In-app language choice: follow Android system locale or explicitly select English / Japanese.
 */
enum class AppLanguage(val storageKey: String, val languageTag: String?) {
    System("system", null),
    English("english", "en"),
    Japanese("japanese", "ja");

    companion object {
        fun fromStorageKey(value: String?): AppLanguage =
            entries.firstOrNull { it.storageKey == value } ?: System
    }
}

/**
 * Keyboard page set shown in the tab bar (all functions remain typeable in every mode).
 */
enum class KeyboardMode(val storageKey: String) {
    Standard("standard"),
    Matrix("matrix"),
    Statistics("statistics");

    companion object {
        fun fromStorageKey(value: String?): KeyboardMode =
            entries.firstOrNull { it.storageKey == value } ?: Standard
    }
}

/**
 * Persisted user preferences. Pure interface so unit tests run without Android runtime.
 */
interface SettingsStorage {
    var angleUnit: AngleUnit
    var decimalDigits: Int
    var language: AppLanguage
    var keyboardMode: KeyboardMode
    var historyGrouping: HistoryGrouping

    companion object {
        const val DEFAULT_DIGITS: Int = 12
        const val MIN_DIGITS: Int = 4
        const val MAX_DIGITS: Int = 50
    }
}

class InMemorySettingsStorage(
    angleUnit: AngleUnit = AngleUnit.Radians,
    decimalDigits: Int = SettingsStorage.DEFAULT_DIGITS,
    language: AppLanguage = AppLanguage.System,
    keyboardMode: KeyboardMode = KeyboardMode.Standard,
    historyGrouping: HistoryGrouping = HistoryGrouping.Day,
) : SettingsStorage {
    override var angleUnit: AngleUnit = angleUnit
    override var decimalDigits: Int = decimalDigits.coerceIn(SettingsStorage.MIN_DIGITS, SettingsStorage.MAX_DIGITS)
        set(value) {
            field = value.coerceIn(SettingsStorage.MIN_DIGITS, SettingsStorage.MAX_DIGITS)
        }
    override var language: AppLanguage = language
    override var keyboardMode: KeyboardMode = keyboardMode
    override var historyGrouping: HistoryGrouping = historyGrouping
}

class SharedPreferencesSettingsStorage(
    private val preferences: SharedPreferences,
) : SettingsStorage {
    override var angleUnit: AngleUnit
        get() = if (preferences.getString(KEY_ANGLE_UNIT, null) == "degrees") {
            AngleUnit.Degrees
        } else {
            AngleUnit.Radians
        }
        set(value) {
            val stored = if (value == AngleUnit.Degrees) "degrees" else "radians"
            preferences.edit { putString(KEY_ANGLE_UNIT, stored) }
        }

    override var decimalDigits: Int
        get() {
            val stored = preferences.getInt(KEY_DECIMAL_DIGITS, 0)
            return if (stored == 0) {
                SettingsStorage.DEFAULT_DIGITS
            } else {
                stored.coerceIn(SettingsStorage.MIN_DIGITS, SettingsStorage.MAX_DIGITS)
            }
        }
        set(value) {
            val clamped = value.coerceIn(SettingsStorage.MIN_DIGITS, SettingsStorage.MAX_DIGITS)
            preferences.edit { putInt(KEY_DECIMAL_DIGITS, clamped) }
        }

    override var language: AppLanguage
        get() = AppLanguage.fromStorageKey(preferences.getString(KEY_LANGUAGE, null))
        set(value) {
            preferences.edit { putString(KEY_LANGUAGE, value.storageKey) }
        }

    override var keyboardMode: KeyboardMode
        get() = KeyboardMode.fromStorageKey(preferences.getString(KEY_KEYBOARD_MODE, null))
        set(value) {
            preferences.edit { putString(KEY_KEYBOARD_MODE, value.storageKey) }
        }

    override var historyGrouping: HistoryGrouping
        get() = HistoryGrouping.fromStorageKey(preferences.getString(KEY_HISTORY_GROUPING, null))
        set(value) {
            preferences.edit { putString(KEY_HISTORY_GROUPING, value.storageKey) }
        }

    companion object {
        private const val KEY_ANGLE_UNIT = "angleUnit"
        private const val KEY_DECIMAL_DIGITS = "decimalDigits"
        private const val KEY_LANGUAGE = "language"
        private const val KEY_KEYBOARD_MODE = "keyboardMode"
        private const val KEY_HISTORY_GROUPING = "historyGrouping"

        fun create(context: Context): SharedPreferencesSettingsStorage =
            SharedPreferencesSettingsStorage(
                context.getSharedPreferences("mantissa_settings", Context.MODE_PRIVATE),
            )
    }
}
