package com.ni6hant.camera_to_pdf.core.validation

/**
 * Rules for page ordering. A reorder is only accepted when the new order is a
 * permutation of the current page IDs - every page exactly once.
 */
object PageOrder {

    fun isValidPermutation(current: List<String>, proposed: List<String>): Boolean {
        if (current.size != proposed.size) return false
        if (current.toSet().size != current.size) return false // corrupt input
        return current.toSet() == proposed.toSet() && proposed.toSet().size == proposed.size
    }

    /** Moves the item at [from] to index [to], returning null on bad indices. */
    fun move(ids: List<String>, from: Int, to: Int): List<String>? {
        if (from !in ids.indices || to !in ids.indices || from == to) return null
        val mutable = ids.toMutableList()
        val item = mutable.removeAt(from)
        mutable.add(to, item)
        return mutable
    }
}
