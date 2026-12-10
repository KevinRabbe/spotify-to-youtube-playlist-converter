package com.kevin.personalmusic

internal data class OfflineContentIdentity(val sha256: String, val byteSize: Long)

/** Treat cached references as usable only when the current server manifest still identifies the same bytes. */
internal object OfflineReferencePolicy {
    fun matchesCurrentContent(referenceHash: String, referenceSize: Long, current: OfflineContentIdentity?): Boolean {
        if (current == null || referenceSize <= 0 || current.byteSize <= 0) return false
        if (!referenceHash.matches(HASH_PATTERN) || !current.sha256.matches(HASH_PATTERN)) return false
        return referenceSize == current.byteSize && referenceHash.equals(current.sha256, ignoreCase = true)
    }

    private val HASH_PATTERN = Regex("[a-fA-F0-9]{64}")
}
