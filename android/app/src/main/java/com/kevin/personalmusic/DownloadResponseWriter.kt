package com.kevin.personalmusic

import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.IOException

/** Write only the response bytes authorized by the validated range plan. */
internal object DownloadResponseWriter {
    fun copy(
        input: InputStream,
        partFile: File,
        plan: DownloadWritePlan,
        expectedSize: Long,
        onProgress: (Long, Long) -> Unit = { _, _ -> },
    ) {
        FileOutputStream(partFile, plan.append).use { output ->
            var written = if (plan.append) plan.responseStart else 0L
            var responseBytes = 0L
            try {
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    if (responseBytes + count > plan.maxResponseBytes || written + count > expectedSize) {
                        throw IOException("The server sent more audio bytes than the verified range allows.")
                    }
                    output.write(buffer, 0, count)
                    responseBytes += count
                    written += count
                    onProgress(written, expectedSize)
                }
            } finally {
                // Preserve a resumable prefix even when the network stream is interrupted.
                output.fd.sync()
            }
        }
    }
}
