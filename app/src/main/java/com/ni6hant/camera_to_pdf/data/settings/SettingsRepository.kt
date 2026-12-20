package com.ni6hant.camera_to_pdf.data.settings

import android.content.Context
import com.ni6hant.camera_to_pdf.core.ocr.OcrScript
import com.ni6hant.camera_to_pdf.core.ocr.ScriptSelector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * On-device OCR preferences. All models ship inside the APK, so these settings
 * only choose which recognizers run - nothing is downloaded.
 */
class SettingsRepository(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("ocr-settings", Context.MODE_PRIVATE)

    private val _enabledScripts = MutableStateFlow(loadEnabledScripts())
    val enabledScripts: StateFlow<Set<OcrScript>> = _enabledScripts

    private val _primaryScript = MutableStateFlow(loadPrimaryScript())
    val primaryScript: StateFlow<OcrScript?> = _primaryScript

    private val _recognizeAll = MutableStateFlow(prefs.getBoolean(KEY_RECOGNIZE_ALL, false))
    val recognizeAll: StateFlow<Boolean> = _recognizeAll

    fun setEnabledScripts(scripts: Set<OcrScript>) {
        val normalized = scripts.ifEmpty { setOf(OcrScript.LATIN) }
        prefs.edit().putStringSet(KEY_ENABLED, normalized.map { it.name }.toSet()).apply()
        _enabledScripts.value = normalized
    }

    fun setPrimaryScript(script: OcrScript?) {
        prefs.edit().apply {
            if (script == null) remove(KEY_PRIMARY) else putString(KEY_PRIMARY, script.name)
        }.apply()
        _primaryScript.value = script
    }

    fun setRecognizeAll(value: Boolean) {
        prefs.edit().putBoolean(KEY_RECOGNIZE_ALL, value).apply()
        _recognizeAll.value = value
    }

    private fun loadEnabledScripts(): Set<OcrScript> {
        val stored = prefs.getStringSet(KEY_ENABLED, null)
            ?: return ScriptSelector.scriptsForLocales()
        val parsed = stored.mapNotNull { name ->
            runCatching { OcrScript.valueOf(name) }.getOrNull()
        }.toSet()
        return parsed.ifEmpty { setOf(OcrScript.LATIN) }
    }

    private fun loadPrimaryScript(): OcrScript? =
        prefs.getString(KEY_PRIMARY, null)?.let { name ->
            runCatching { OcrScript.valueOf(name) }.getOrNull()
        }

    private companion object {
        const val KEY_ENABLED = "enabled_scripts"
        const val KEY_PRIMARY = "primary_script"
        const val KEY_RECOGNIZE_ALL = "recognize_all"
    }
}
