package com.wa.bridge.whatsbridge

import okhttp3.MediaType
import okhttp3.RequestBody
import okio.BufferedSink
import java.io.IOException

/**
 * Part A6.5: an upload body that tells [onProgress] how many bytes have gone to the socket. When
 * [onProgress] returns false (the upload was called off) it stops with an [IOException], which
 * ends the request.
 */
internal class ProgressRequestBody(
    private val bytes: ByteArray,
    private val type: MediaType?,
    private val onProgress: (sent: Long, total: Long) -> Boolean
) : RequestBody() {
    override fun contentType(): MediaType? = type

    override fun contentLength(): Long = bytes.size.toLong()

    override fun writeTo(sink: BufferedSink) {
        val total = bytes.size.toLong()
        if (!onProgress(0L, total)) throw IOException(Whatsbridge.UPLOAD_CANCELLED)
        var offset = 0
        while (offset < bytes.size) {
            val n = minOf(CHUNK, bytes.size - offset)
            sink.write(bytes, offset, n)
            // Counted once it reaches the socket, not when it lands in OkHttp's buffer.
            sink.flush()
            offset += n
            if (!onProgress(offset.toLong(), total)) throw IOException(Whatsbridge.UPLOAD_CANCELLED)
        }
    }

    /** One body can be sent again (a retry inside OkHttp), so it isn't one-shot. */
    override fun isOneShot(): Boolean = false

    private companion object {
        const val CHUNK = 32 * 1024
    }
}
