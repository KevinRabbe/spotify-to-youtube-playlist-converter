package com.kevin.personalmusic

import okhttp3.OkHttpClient
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.io.File
import java.io.IOException
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.TimeUnit

class ResumableDownloadIntegrationTest {
    @Test
    fun interruptedOkHttpTransferResumesAtPersistedPrefixAndReconstructsExactBlob() {
        val audio = byteArrayOf(11, 12, 13, 14, 15, 16, 17, 18)
        val server = ServerSocket(0)
        val requestedRanges = mutableListOf<String?>()
        val serverFailure = AtomicReference<Throwable?>()
        val serverThread = Thread {
            try {
                repeat(2) { attempt ->
                    server.accept().use { socket ->
                        socket.soTimeout = 2_000
                        val request = readRequestHeaders(socket)
                        val range = request.lineSequence().firstOrNull { it.startsWith("range:", ignoreCase = true) }
                            ?.substringAfter(':')?.trim()
                        requestedRanges += range
                        val headers = socket.getOutputStream()
                        if (attempt == 0) {
                            headers.write("HTTP/1.1 200 OK\r\nContent-Length: 8\r\nConnection: close\r\n\r\n".toByteArray())
                            headers.write(audio, 0, 4)
                            headers.flush()
                            // Closing this socket cleanly leaves the declared Content-Length short,
                            // which OkHttp reports as a truncated response after delivering the prefix.
                        } else {
                            check(range == "bytes=4-") { "Expected the resumed request at byte 4, got $range" }
                            headers.write("HTTP/1.1 206 Partial Content\r\nContent-Range: bytes 4-7/8\r\nContent-Length: 4\r\nConnection: close\r\n\r\n".toByteArray())
                            headers.write(audio, 4, 4)
                            headers.flush()
                        }
                    }
                }
            } catch (error: Throwable) {
                serverFailure.set(error)
            }
        }.apply { isDaemon = true; start() }
        val directory = Files.createTempDirectory("pm-okhttp-resume").toFile()
        val part = File(directory, "track.part")
        val client = OkHttpClient.Builder()
            .retryOnConnectionFailure(false)
            .connectTimeout(2, TimeUnit.SECONDS)
            .readTimeout(2, TimeUnit.SECONDS)
            .build()
        try {
            try {
                ResumableDownload.fetch(client, "http://127.0.0.1:${server.localPort}/audio", part, audio.size.toLong())
                throw AssertionError("Expected the server's interrupted response to fail")
            } catch (_: IOException) {
                // The durable prefix is deliberately retained for the next attempt.
            }
            assertEquals("The interrupted response must persist its received prefix", true, part.exists())
            assertArrayEquals(audio.copyOfRange(0, 4), part.readBytes())

            ResumableDownload.fetch(client, "http://127.0.0.1:${server.localPort}/audio", part, audio.size.toLong())

            assertEquals(listOf(null, "bytes=4-"), requestedRanges)
            serverFailure.get()?.let { throw AssertionError("Synthetic server failed", it) }
            assertArrayEquals(audio, part.readBytes())
            assertFalse(part.length() > audio.size)
        } finally {
            client.dispatcher.executorService.shutdownNow()
            client.connectionPool.evictAll()
            server.close()
            serverThread.join(2_000)
            directory.deleteRecursively()
        }
    }

    private fun readRequestHeaders(socket: Socket): String {
        val input = socket.getInputStream()
        val bytes = ArrayList<Byte>()
        var matched = 0
        while (matched < 4) {
            val value = input.read()
            if (value < 0) throw IOException("Client closed before sending complete request headers")
            bytes += value.toByte()
            matched = when {
                matched == 0 && value == 13 -> 1
                matched == 1 && value == 10 -> 2
                matched == 2 && value == 13 -> 3
                matched == 3 && value == 10 -> 4
                value == 13 -> 1
                else -> 0
            }
        }
        return bytes.toByteArray().toString(Charsets.ISO_8859_1)
    }

    @Test
    fun serverThatIgnoresRangeRestartsFileInsteadOfAppendingDuplicateBytes() {
        val audio = byteArrayOf(1, 2, 3, 4, 5)
        var observedRange: String? = null
        val server = ServerSocket(0)
        val serverThread = Thread {
            server.accept().use { socket ->
                val request = readRequestHeaders(socket)
                observedRange = request.lineSequence().firstOrNull { it.startsWith("range:", ignoreCase = true) }
                    ?.substringAfter(':')?.trim()
                val output = socket.getOutputStream()
                output.write("HTTP/1.1 200 OK\r\nContent-Length: ${audio.size}\r\nConnection: close\r\n\r\n".toByteArray())
                output.write(audio)
                output.flush()
            }
        }.apply { isDaemon = true; start() }
        val directory = Files.createTempDirectory("pm-okhttp-range-ignore").toFile()
        val part = File(directory, "track.part").apply { writeBytes(byteArrayOf(9, 9)) }
        try {
            ResumableDownload.fetch(OkHttpClient(), "http://127.0.0.1:${server.localPort}/audio", part, audio.size.toLong())
            assertEquals("bytes=2-", observedRange)
            assertArrayEquals(audio, part.readBytes())
        } finally {
            server.close()
            serverThread.join(2_000)
            directory.deleteRecursively()
        }
    }
}
