package com.ni6hant.camera_to_pdf.core.validation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PageOrderTest {

    private val ids = listOf("a", "b", "c", "d")

    @Test
    fun `same ids in a different order are a valid permutation`() {
        assertTrue(PageOrder.isValidPermutation(ids, listOf("d", "b", "a", "c")))
    }

    @Test
    fun `missing page is rejected`() {
        assertFalse(PageOrder.isValidPermutation(ids, listOf("a", "b", "c")))
    }

    @Test
    fun `duplicate page is rejected`() {
        assertFalse(PageOrder.isValidPermutation(ids, listOf("a", "b", "b", "d")))
    }

    @Test
    fun `unknown page is rejected`() {
        assertFalse(PageOrder.isValidPermutation(ids, listOf("a", "b", "c", "z")))
    }

    @Test
    fun `move shifts an item and preserves all ids`() {
        val moved = PageOrder.move(ids, from = 0, to = 2)
        assertEquals(listOf("b", "c", "a", "d"), moved)
        assertTrue(PageOrder.isValidPermutation(ids, moved!!))
    }

    @Test
    fun `move with invalid indices returns null`() {
        assertNull(PageOrder.move(ids, from = -1, to = 2))
        assertNull(PageOrder.move(ids, from = 0, to = 9))
        assertNull(PageOrder.move(ids, from = 1, to = 1))
    }
}
