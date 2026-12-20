package com.ni6hant.camera_to_pdf.core.model

/**
 * User-facing error categories. Technical details are logged locally with
 * sensitive content redacted; the UI only shows these friendly messages.
 */
sealed class AppError(val userMessage: String) {
    data object PermissionDenied : AppError("Camera permission is required to take photos.")
    data object CameraUnavailable : AppError("The camera is not available on this device.")
    data object ImageDecodeFailed : AppError("The selected image could not be read.")
    data object ProcessingFailed : AppError("The image could not be processed.")
    data object OcrUnavailable : AppError("Text recognition is not available on this device.")
    data object OcrFailed : AppError("Text recognition failed for this page.")
    data object ExportCancelled : AppError("Export was cancelled.")
    data object ExportFailed : AppError("The PDF could not be saved.")
    data object StorageLow : AppError("Not enough storage space to save the file.")
    data class Unknown(val detail: String? = null) : AppError("Something went wrong. Please try again.")
}
