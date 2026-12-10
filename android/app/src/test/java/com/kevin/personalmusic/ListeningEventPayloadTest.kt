package com.kevin.personalmusic

import org.junit.Assert.assertEquals
import org.junit.Test

class ListeningEventPayloadTest {
    @Test
    fun streamedAndOfflineEventsShareTheSamePlayedPayload() {
        val payload = listeningEventPayload(PendingListeningEvent("id", "track", 45_000, "2026-12-10T00:00:00Z"))
        assertEquals("track", payload["track_id"])
        assertEquals(45_000L, payload["listened_ms"])
        assertEquals("played", payload["event_type"])
    }

    @Test
    fun skippedClassificationSurvivesApiSerialization() {
        val payload = listeningEventPayload(PendingListeningEvent("id", "track", 3_000, "now", "skipped"))
        assertEquals("skipped", payload["event_type"])
    }
}
