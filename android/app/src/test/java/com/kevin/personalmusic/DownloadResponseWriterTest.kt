package com.kevin.personalmusic

import java.io.ByteArrayInputStream
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadResponseWriterTest {
    @Test
    fun appendsOnlyTheValidatedRangeAndReportsAbsoluteProgress() {
        val directory = Files.createTempDirectory("pm-range-append").toFile()
        try {
            val part = File(directory, "track.part").apply { writeBytes(byteArrayOf(1, 2, 3)) }
            val progress = mutableListOf<Long>()
            DownloadResponseWriter.copy(
                ByteArrayInputStream(byteArrayOf(4, 5, 6)), part,
                DownloadRangePolicy.resolve(3, 6, 206, "bytes 3-5/6"), 6,
            ) { written, _ -> progress += written }
            assertArrayEquals(byteArrayOf(1, 2, 3, 4, 5, 6), part.readBytes())
            assertEquals(listOf(6L), progress)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun restartsFromZeroWhenServerIgnoresRange() {
        val directory = Files.createTempDirectory("pm-range-restart").toFile()
        try {
            val part = File(directory, "track.part").apply { writeBytes(byteArrayOf(9, 9, 9)) }
            DownloadResponseWriter.copy(
                ByteArrayInputStream(byteArrayOf(1, 2, 3, 4)), part,
                DownloadRangePolicy.resolve(3, 4, 200, null), 4,
            )
            assertArrayEquals(byteArrayOf(1, 2, 3, 4), part.readBytes())
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun rejectsAndDoesNotWriteBytesBeyondTheValidatedRange() {
        val directory = Files.createTempDirectory("pm-range-overflow").toFile()
        try {
            val part = File(directory, "track.part").apply { writeBytes(byteArrayOf(1, 2)) }
            try {
                DownloadResponseWriter.copy(
                    object : FilterInputStream(ByteArrayInputStream(byteArrayOf(3, 4, 5))) {
                        override fun read(buffer: ByteArray, offset: Int, length: Int): Int = super.read(buffer, offset, minOf(length, 1))
                    }, part,
                    DownloadRangePolicy.resolve(2, 5, 206, "bytes 2-3/5"), 5,
                )
                throw AssertionError("Expected an oversized response to fail")
            } catch (_: IOException) {
                // The verified prefix is retained so a later bounded range request can resume it.
            }
            assertArrayEquals(byteArrayOf(1, 2, 3, 4), part.readBytes())
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun preservesAFlushedPartialFileWhenTheNetworkReadFails() {
        val directory = Files.createTempDirectory("pm-range-interrupted").toFile()
        try {
            val part = File(directory, "track.part")
            val input = object : InputStream() {
                private var next = 1
                override fun read(): Int {
                    if (next > 3) throw IOException("synthetic connection interruption")
                    return next++
                }
            }
            try {
                DownloadResponseWriter.copy(
                    input, part, DownloadRangePolicy.resolve(0, 5, 200, null), 5,
                )
                throw AssertionError("Expected the synthetic connection interruption")
            } catch (_: IOException) {
                // Partial data is kept durable for a subsequent resume attempt.
            }
            assertArrayEquals(byteArrayOf(1, 2, 3), part.readBytes())
        } finally {
            directory.deleteRecursively()
        }
    }
}
