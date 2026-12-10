package com.kevin.personalmusic

import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/** Verifies app-private offline blobs and avoids rehashing an unchanged verified file. */
internal object ContentHashFiles {
    private data class Stamp(val length: Long, val modifiedAt: Long, val sha256: String)
    private val verified = ConcurrentHashMap<String, Stamp>()

    fun matches(file: File, expectedSize: Long, expectedSha256: String): Boolean {
        if (!file.isFile) return false
        val key = file.absolutePath
        val stamp = Stamp(file.length(), file.lastModified(), expectedSha256.lowercase())
        if (expectedSize <= 0 || stamp.length != expectedSize) {
            verified.remove(key)
            return false
        }
        if (verified[key] == stamp) return true
        val actual = sha256(file)
        if (!actual.equals(expectedSha256, ignoreCase = true)) {
            verified.remove(key)
            return false
        }
        verified[key] = stamp
        return true
    }

    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(128 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
