package com.ni6hant.camera_to_pdf.core.validation

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Default export file names. Uses an explicit English locale so the month
 * abbreviation and AM/PM markers are stable regardless of device locale, and
 * a 12-hour clock because 24-hour time is unfamiliar to many users.
 *
 * Pattern: yyyy-MMM-dd_hh_mm_a -> e.g. "2026-Dec-31_04_45_PM.pdf"
 */
object ExportNaming {

    const val PATTERN = "yyyy-MMM-dd_hh_mm_a"

    fun defaultPdfName(timestamp: Long): String {
        val formatted = SimpleDateFormat(PATTERN, Locale.ENGLISH).format(Date(timestamp))
        return "$formatted.pdf"
    }
}
