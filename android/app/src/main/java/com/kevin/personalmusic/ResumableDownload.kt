package com.kevin.personalmusic

import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException

/** Execute one bounded HTTP transfer attempt into a resumable partial file. */
internal object ResumableDownload {
    fun fetch(
        client: OkHttpClient,
        url: String,
        partFile: File,
        expectedSize: Long,
        onProgress: (Long, Long) -> Unit = { _, _ -> },
    ) {
        if (expectedSize <= 0) throw IOException("The server returned an invalid audio file size.")
        var offset = partFile.length()
        if (offset >= expectedSize) {
            if (partFile.exists() && !partFile.delete()) throw IOException("Could not reset the partial audio download.")
            offset = 0
        }
        val request = Request.Builder().url(url).apply {
            if (offset > 0) header("Range", "bytes=$offset-")
        }.build()
        client.newCall(request).execute().use { response ->
            val plan = DownloadRangePolicy.resolve(offset, expectedSize, response.code, response.header("Content-Range"))
            val body = response.body ?: throw IOException("The server returned an empty audio file.")
            body.byteStream().use { input ->
                DownloadResponseWriter.copy(
                    input, partFile, plan, expectedSize,
                    responseLength = body.contentLength().takeIf { it >= 0 },
                    onProgress = onProgress,
                )
            }
        }
    }
}
