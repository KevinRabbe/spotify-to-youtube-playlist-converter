package com.kevin.personalmusic

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadRangePolicyTest {
    @Test
    fun acceptsExactResumeRangeAndLimitsTheResponseToThatRange() {
        val plan = DownloadRangePolicy.resolve(4, 10, 206, "bytes 4-9/10")
        assertTrue(plan.append)
        assertEquals(4L, plan.responseStart)
        assertEquals(6L, plan.maxResponseBytes)
    }

    @Test
    fun restartsWhenServerIgnoresTheRangeRequest() {
        val plan = DownloadRangePolicy.resolve(4, 10, 200, null)
        assertFalse(plan.append)
        assertEquals(0L, plan.responseStart)
        assertEquals(10L, plan.maxResponseBytes)
    }

    @Test
    fun acceptsInitialFullResponseAndValidZeroBasedPartialResponse() {
        val full = DownloadRangePolicy.resolve(0, 10, 200, null)
        assertFalse(full.append)
        assertEquals(10L, full.maxResponseBytes)

        val partial = DownloadRangePolicy.resolve(0, 10, 206, "bytes 0-3/10")
        assertFalse(partial.append)
        assertEquals(4L, partial.maxResponseBytes)
    }

    @Test
    fun rejectsIncorrectOrMalformedContentRangesAndHttpErrors() {
        listOf(
            Triple(4L, 10L, "bytes 3-9/10"),
            Triple(4L, 10L, "bytes 4-9/11"),
            Triple(4L, 10L, "bytes 4-3/10"),
            Triple(4L, 10L, "bytes 4-10/10"),
            Triple(4L, 10L, "bytes 4-9/*"),
        ).forEach { (offset, size, range) ->
            assertThrowsIOException { DownloadRangePolicy.resolve(offset, size, 206, range) }
        }
        assertThrowsIOException { DownloadRangePolicy.resolve(4, 10, 416, "bytes */10") }
        assertThrowsIOException { DownloadRangePolicy.resolve(10, 10, 206, "bytes 10-10/10") }
    }

    private fun assertThrowsIOException(action: () -> Unit) {
        try {
            action()
            throw AssertionError("Expected IOException")
        } catch (_: IOException) {
            // Expected: malformed or mismatched server range metadata must never be appended.
        }
    }
}
