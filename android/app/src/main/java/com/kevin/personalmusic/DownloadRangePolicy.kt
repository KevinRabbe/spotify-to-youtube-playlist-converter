package com.kevin.personalmusic

import java.io.IOException

internal data class DownloadWritePlan(
    val append: Boolean,
    val responseStart: Long,
    val maxResponseBytes: Long,
)

/** Validate a server response before writing or appending it to an offline audio blob. */
internal object DownloadRangePolicy {
    private val CONTENT_RANGE = Regex("bytes\\s+(\\d+)-(\\d+)/(\\d+)", RegexOption.IGNORE_CASE)

    fun resolve(offset: Long, expectedSize: Long, statusCode: Int, contentRange: String?): DownloadWritePlan {
        if (expectedSize <= 0 || offset < 0 || offset >= expectedSize) {
            throw IOException("The saved partial download has an invalid offset.")
        }
        if (statusCode == 200) {
            // Some proxies ignore Range. Restart from byte zero rather than appending a full response.
            return DownloadWritePlan(append = false, responseStart = 0, maxResponseBytes = expectedSize)
        }
        if (statusCode != 206) throw IOException("Download failed ($statusCode).")
        val match = contentRange?.let(CONTENT_RANGE::matchEntire)
            ?: throw IOException("The server returned an invalid resume response.")
        val start = match.groupValues[1].toLongOrNull()
            ?: throw IOException("The server returned an invalid resume response.")
        val end = match.groupValues[2].toLongOrNull()
            ?: throw IOException("The server returned an invalid resume response.")
        val total = match.groupValues[3].toLongOrNull()
            ?: throw IOException("The server returned an invalid resume response.")
        if (start != offset || end < start || total != expectedSize || end >= total) {
            throw IOException("The server returned an unexpected byte range.")
        }
        return DownloadWritePlan(append = offset > 0, responseStart = start, maxResponseBytes = end - start + 1)
    }
}
