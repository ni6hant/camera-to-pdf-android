package com.ni6hant.camera_to_pdf.ui.settings

import androidx.lifecycle.ViewModel
import com.ni6hant.camera_to_pdf.core.ocr.OcrScript
import com.ni6hant.camera_to_pdf.data.settings.SettingsRepository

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
