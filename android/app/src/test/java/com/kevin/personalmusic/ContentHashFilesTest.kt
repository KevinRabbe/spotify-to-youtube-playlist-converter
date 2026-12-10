package com.kevin.personalmusic

import java.io.File
import java.security.MessageDigest
import java.nio.file.Files
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContentHashFilesTest {
    private fun hash(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    @Test
    fun acceptsOnlyTheExpectedSizeAndHash() {
        val directory = Files.createTempDirectory("pm-audio-hash-test").toFile()
        try {
            val audio = byteArrayOf(1, 2, 3, 4, 5, 6)
            val file = File(directory, "track.blob").apply { writeBytes(audio) }
            assertTrue(ContentHashFiles.matches(file, audio.size.toLong(), hash(audio)))
            assertFalse(ContentHashFiles.matches(file, audio.size.toLong() - 1, hash(audio)))
            assertFalse(ContentHashFiles.matches(file, audio.size.toLong(), hash(byteArrayOf(6, 5, 4, 3, 2, 1))))
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun detectsSameLengthFileCorruptionAfterVerification() {
        val directory = Files.createTempDirectory("pm-audio-corrupt-test").toFile()
        try {
            val original = byteArrayOf(10, 20, 30, 40)
            val file = File(directory, "track.blob").apply { writeBytes(original) }
            val expected = hash(original)
            assertTrue(ContentHashFiles.matches(file, original.size.toLong(), expected))
            val changedTime = file.lastModified() + 5_000
            file.writeBytes(byteArrayOf(10, 20, 30, 41))
            file.setLastModified(changedTime)
            assertFalse(ContentHashFiles.matches(file, original.size.toLong(), expected))
        } finally {
            directory.deleteRecursively()
        }
    }
}
