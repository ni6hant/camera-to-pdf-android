package com.ni6hant.camera_to_pdf.core.validation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FilenameValidatorTest {

    @Test
    fun `simple names are valid`() {
        assertTrue(FilenameValidator.isValid("scan"))
        assertTrue(FilenameValidator.isValid("My document 2026-01-01"))
        assertTrue(FilenameValidator.isValid("report.pdf"))
        assertTrue(FilenameValidator.isValid("receipt_001"))
    }

    @Test
    fun `blank name is invalid`() {
        assertFalse(FilenameValidator.isValid(""))
        assertFalse(FilenameValidator.isValid("   "))
    }

    @Test
    fun `reserved characters are rejected`() {
        listOf("a/b", "a\\b", "a:b", "a*b", "a?b", "a\"b", "a<b", "a>b", "a|b").forEach {
            assertFalse("expected invalid: $it", FilenameValidator.isValid(it))
        }
    }

    @Test
    fun `windows reserved device names are rejected`() {
        assertFalse(FilenameValidator.isValid("CON"))
        assertFalse(FilenameValidator.isValid("con.pdf"))
        assertFalse(FilenameValidator.isValid("LPT1"))
    }

    @Test
    fun `trailing dot is rejected`() {
        assertFalse(FilenameValidator.isValid("report."))
    }

    @Test
    fun `pdf extension is added when missing`() {
        assertEquals("scan.pdf", FilenameValidator.ensurePdfExtension("scan"))
        assertEquals("scan.pdf", FilenameValidator.ensurePdfExtension("scan.pdf"))
        assertEquals("scan.PDF", FilenameValidator.ensurePdfExtension("scan.PDF"))
    }

    @Test
    fun `sanitize removes unsupported characters`() {
        val sanitized = FilenameValidator.sanitize("Scan: 2026/01/01 * draft")
        assertTrue(FilenameValidator.isValid(sanitized))
        assertTrue(sanitized.endsWith(".pdf"))
        assertFalse(sanitized.contains("/"))
        assertFalse(sanitized.contains(":"))
    }
}
