package com.ni6hant.camera_to_pdf.processing.pdf

import java.io.OutputStream

/**
 * Counts written bytes without retaining them, so PDF size can be measured by
 * running the real exporter with bounded memory.
 */
class CountingOutputStream : OutputStream() {

    var bytesWritten: Long = 0L
        private set

    override fun write(b: Int) {
        bytesWritten++
    }

    override fun write(b: ByteArray, off: Int, len: Int) {
        bytesWritten += len
    }

    override fun flush() = Unit

    override fun close() = Unit
}
