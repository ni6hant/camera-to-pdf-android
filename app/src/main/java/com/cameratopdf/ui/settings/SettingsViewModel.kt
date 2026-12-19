package com.cameratopdf.ui.settings

import androidx.lifecycle.ViewModel
import com.cameratopdf.core.ocr.OcrScript
import com.cameratopdf.data.settings.SettingsRepository

class SettingsViewModel(
    private val settings: SettingsRepository
) : ViewModel() {

    val enabledScripts = settings.enabledScripts
    val primaryScript = settings.primaryScript
    val recognizeAll = settings.recognizeAll

    fun toggleScript(script: OcrScript, enabled: Boolean) {
        val current = enabledScripts.value.toMutableSet()
        if (enabled) current += script else current -= script
        settings.setEnabledScripts(current)
    }

    fun setPrimaryScript(script: OcrScript?) = settings.setPrimaryScript(script)

    fun setRecognizeAll(value: Boolean) = settings.setRecognizeAll(value)
}
