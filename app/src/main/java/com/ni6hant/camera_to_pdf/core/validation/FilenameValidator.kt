package com.ni6hant.camera_to_pdf.core.validation

/** Validates user-supplied export file names. */
object FilenameValidator {
    const val MAX_LENGTH = 120

    private val invalidChars = Regex("[\\\\/:*?\"<>|\\u0000-\\u001F]")
    private val reservedNames = setOf(
        "CON", "PRN", "AUX", "NUL",
        "COM1", "COM2", "COM3", "COM4", "COM5", "COM6", "COM7", "COM8", "COM9",
        "LPT1", "LPT2", "LPT3", "LPT4", "LPT5", "LPT6", "LPT7", "LPT8", "LPT9"
    )

    sealed interface Result {
        data object Valid : Result
        data class Invalid(val reason: String) : Result
    }

    fun validate(rawName: String): Result {
        val name = ensurePdfExtension(rawName.trim())
        val base = name.removeSuffix(".pdf")
        return when {
            base.isBlank() -> Result.Invalid("Enter a file name.")
            name.length > MAX_LENGTH -> Result.Invalid("The file name is too long.")
            invalidChars.containsMatchIn(base) -> Result.Invalid("The file name contains unsupported characters.")
            base.trimEnd('.', ' ').uppercase() in reservedNames -> Result.Invalid("That file name is reserved.")
            base.endsWith(".") -> Result.Invalid("The file name cannot end with a dot.")
            else -> Result.Valid
        }
    }

    fun isValid(rawName: String): Boolean = validate(rawName) is Result.Valid

    /** Adds a `.pdf` extension when missing. */
    fun ensurePdfExtension(name: String): String =
        if (name.lowercase().endsWith(".pdf")) name else "$name.pdf"

    /** Replaces unsupported characters so a name is always accepted. */
    fun sanitize(name: String): String {
        val cleaned = name.replace(invalidChars, "_").trim().trimEnd('.', ' ')
        val base = ensurePdfExtension(if (cleaned.isBlank()) "scan" else cleaned)
        return base.take(MAX_LENGTH)
    }
}
