package com.kevin.personalmusic

/** Wire representation shared by the API client and JVM contract tests. */
internal fun listeningEventPayload(event: PendingListeningEvent): Map<String, Any> = mapOf(
    "id" to event.id,
    "track_id" to event.trackId,
    "listened_ms" to event.listenedMs,
    "occurred_at" to event.occurredAt,
    "event_type" to if (event.eventType == "skipped") "skipped" else "played",
)
