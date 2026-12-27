package dev.kosuke.mantissa

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import dev.kosuke.mantissa.model.AppLanguage
import dev.kosuke.mantissa.model.AppModel
import dev.kosuke.mantissa.model.HistoryStore
import dev.kosuke.mantissa.model.SharedPreferencesSettingsStorage
import dev.kosuke.mantissa.ui.screens.CalculatorScreen
import dev.kosuke.mantissa.ui.theme.LocalMantissaPalette
import dev.kosuke.mantissa.ui.theme.MantissaTheme
import java.io.File
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

class MantissaViewModel(application: Application) : AndroidViewModel(application) {
    private val modelScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val appModel: AppModel = AppModel(
        history = HistoryStore(file = File(application.filesDir, "history.json")),
        storage = SharedPreferencesSettingsStorage.create(application),
        scope = modelScope,
    )

    override fun onCleared() {
        modelScope.cancel()
        super.onCleared()
    }
}

class MainActivity : AppCompatActivity() {
    private val viewModel: MantissaViewModel by lazy {
        ViewModelProvider(this)[MantissaViewModel::class.java]
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (savedInstanceState == null) {
            reconcileLanguageFromAppLocales()
            applyIntentExtras(intent)
        } else if (viewModel.appModel.uiState.value.isEmpty) {
            savedEditorState(savedInstanceState)?.let { saved ->
                viewModel.appModel.restoreEditorStateJson(saved)
            }
        }

        setContent {
            MantissaTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = LocalMantissaPalette.current.background,
                ) {
                    CalculatorScreen(
                        model = viewModel.appModel,
                        onCopyText = ::copyToClipboard,
                        onReadClipboard = ::readFromClipboard,
                        onLanguageSelected = ::selectLanguage,
                    )
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        editorStateFile().delete()
        val saved = viewModel.appModel.exportEditorStateJson() ?: return
        if (saved.length <= MAX_BUNDLED_STATE_LENGTH) {
            outState.putString(STATE_EDITOR_JSON, saved)
            return
        }
        // A very long line, such as a huge factorial reused as input, does not fit in the Binder transaction.
        try {
            editorStateFile().writeText(saved)
            outState.putBoolean(STATE_EDITOR_IN_FILE, true)
        } catch (_: IOException) {
            // Losing the line after process death is better than failing here.
        }
    }

    private fun savedEditorState(state: Bundle): String? {
        state.getString(STATE_EDITOR_JSON)?.let { return it }
        if (!state.getBoolean(STATE_EDITOR_IN_FILE)) return null
        return try {
            editorStateFile().readText()
        } catch (_: IOException) {
            null
        }
    }

    private fun editorStateFile(): File = File(cacheDir, EDITOR_STATE_FILE)

    override fun onStop() {
        // What was just worked out is written at once: leaving the app may be the last thing it does.
        viewModel.appModel.flushRecording()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        reconcileLanguageFromAppLocales()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyIntentExtras(intent)
    }

    private fun applyIntentExtras(launchIntent: Intent?) {
        if (!BuildConfig.DEBUG || launchIntent == null) return
        val input = launchIntent.getStringExtra(EXTRA_INPUT)?.takeIf { it.isNotEmpty() }
        val mode = launchIntent.getStringExtra(EXTRA_KEYBOARD_MODE)?.takeIf { it.isNotBlank() }
        val angleUnit = launchIntent.getStringExtra(EXTRA_ANGLE_UNIT)?.takeIf { it.isNotBlank() }
        if (input != null || mode != null || angleUnit != null) {
            viewModel.appModel.applyLaunchExtras(
                input = input,
                keyboardMode = mode,
                angleUnit = angleUnit,
            )
        }
    }

    private fun reconcileLanguageFromAppLocales() {
        val systemLanguage = languageFromLocales(AppCompatDelegate.getApplicationLocales())
        if (viewModel.appModel.uiState.value.language != systemLanguage) {
            viewModel.appModel.setLanguage(systemLanguage)
        }
    }

    private fun selectLanguage(lang: AppLanguage) {
        viewModel.appModel.setLanguage(lang)
        syncApplicationLocale(lang)
    }

    private fun syncApplicationLocale(lang: AppLanguage) {
        val current = AppCompatDelegate.getApplicationLocales()
        val currentLanguage = languageFromLocales(current)
        if (lang == currentLanguage && (lang != AppLanguage.System || current.isEmpty)) {
            return
        }
        val targetLocales = if (lang.languageTag == null) {
            LocaleListCompat.getEmptyLocaleList()
        } else {
            LocaleListCompat.forLanguageTags(lang.languageTag)
        }
        AppCompatDelegate.setApplicationLocales(targetLocales)
    }

    private fun languageFromLocales(locales: LocaleListCompat): AppLanguage {
        if (locales.isEmpty) return AppLanguage.System
        val primary = locales[0] ?: return AppLanguage.System
        return when (primary.language.lowercase(Locale.ROOT)) {
            "ja" -> AppLanguage.Japanese
            "en" -> AppLanguage.English
            else -> AppLanguage.System
        }
    }

    private fun copyToClipboard(text: String) {
        if (text.isEmpty()) return
        val clipboard = getSystemService(ClipboardManager::class.java) ?: return
        clipboard.setPrimaryClip(ClipData.newPlainText(CLIPBOARD_LABEL, text))
    }

    private fun readFromClipboard(): String? {
        val clipboard = getSystemService(ClipboardManager::class.java) ?: return null
        val clip = clipboard.primaryClip ?: return null
        if (clip.itemCount <= 0) return null
        return clip.getItemAt(0)?.coerceToText(this)?.toString()
    }

    private companion object {
        const val EXTRA_INPUT = "mantissa_input"
        const val EXTRA_KEYBOARD_MODE = "keyboard_mode"
        const val EXTRA_ANGLE_UNIT = "angle_unit"
        const val STATE_EDITOR_JSON = "mantissa_editor_json"
        const val STATE_EDITOR_IN_FILE = "mantissa_editor_in_file"
        const val EDITOR_STATE_FILE = "editor-state.json"
        const val MAX_BUNDLED_STATE_LENGTH = 100_000
        const val CLIPBOARD_LABEL = "Mantissa"
    }
}
