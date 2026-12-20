package com.ni6hant.camera_to_pdf.core.validation

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class ExportNamingTest {

    private lateinit var originalTimeZone: TimeZone

    @Before
    fun setUp() {
        originalTimeZone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
    }

    @After
    fun tearDown() {
        TimeZone.setDefault(originalTimeZone)
    }

    private fun utcTimestamp(
        year: Int,
        month: Int,
        day: Int,
        hour: Int,
        minute: Int
    ): Long = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        clear()
        set(year, month - 1, day, hour, minute, 0)
    }.timeInMillis

    @Test
    fun `afternoon time uses 12-hour clock with PM`() {
        val timestamp = utcTimestamp(2026, 12, 31, 16, 45)
        assertEquals("2026-Dec-31_04_45_PM.pdf", ExportNaming.defaultPdfName(timestamp))
    }

    @Test
    fun `morning time uses AM`() {
        val timestamp = utcTimestamp(2026, 1, 5, 9, 5)
        assertEquals("2026-Jan-05_09_05_AM.pdf", ExportNaming.defaultPdfName(timestamp))
    }

    @Test
    fun `midnight and noon are 12 AM and 12 PM`() {
        assertEquals(
            "2026-Mar-01_12_00_AM.pdf",
            ExportNaming.defaultPdfName(utcTimestamp(2026, 3, 1, 0, 0))
        )
        assertEquals(
            "2026-Mar-01_12_00_PM.pdf",
            ExportNaming.defaultPdfName(utcTimestamp(2026, 3, 1, 12, 0))
        )
    }

    @Test
    fun `default name is always a valid pdf file name`() {
        val names = listOf(
            utcTimestamp(2026, 12, 31, 16, 45),
            utcTimestamp(2025, 6, 1, 0, 0),
            utcTimestamp(2027, 2, 28, 23, 59)
        ).map { ExportNaming.defaultPdfName(it) }
        names.forEach { name ->
            assertTrue(name, FilenameValidator.isValid(name))
            assertTrue(name, name.endsWith(".pdf"))
        }
    }
}
