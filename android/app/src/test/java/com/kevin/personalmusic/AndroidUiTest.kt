package com.kevin.personalmusic

import org.junit.Assert.assertEquals
import org.junit.Test

class AndroidUiTest {
    @Test
    fun durationUsesCompactMinuteAndSecondFormat() {
        assertEquals("—", AndroidUi.duration(0))
        assertEquals("—", AndroidUi.duration(-5))
        assertEquals("0:07", AndroidUi.duration(7))
        assertEquals("12:34", AndroidUi.duration(754))
    }

    @Test
    fun storageSizesUseStableEnglishDecimalFormatting() {
        assertEquals("0 B", AndroidUi.bytes(0))
        assertEquals("1 KB", AndroidUi.bytes(1024))
        assertEquals("2 MB", AndroidUi.bytes(2L * 1024 * 1024))
        assertEquals("1.5 GB", AndroidUi.bytes(1536L * 1024 * 1024))
    }
}
