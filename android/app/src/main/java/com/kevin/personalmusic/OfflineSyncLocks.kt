package com.kevin.personalmusic

import java.util.concurrent.ConcurrentHashMap

/** Serializes playlist-reference mutations with their account's background/manual sync. */
internal object OfflineSyncLocks {
    private val locks = ConcurrentHashMap<String, Any>()

    fun <T> withAccount(accountId: String, action: () -> T): T {
        require(accountId.isNotBlank()) { "An account is required for offline playlist synchronization." }
        val lock = locks.computeIfAbsent(accountId) { Any() }
        return synchronized(lock) { action() }
    }
}

/** Selects final content-addressed blobs for crash cleanup while preserving resumable partials. */
internal object OfflineBlobRecoveryPolicy {
    private val hashPattern = Regex("[a-fA-F0-9]{64}")

    fun orphanBlobNames(fileNames: List<String>, referencedHashes: Set<String>): List<String> {
        val referenced = referencedHashes.mapTo(mutableSetOf()) { it.lowercase() }
        return fileNames.filter { name -> hashPattern.matches(name) && name.lowercase() !in referenced }
    }
}
