package com.kevin.personalmusic

import java.util.concurrent.ConcurrentHashMap

/** Serializes publication and last-reference deletion for one content-addressed blob. */
internal object OfflineBlobLocks {
    private val locks = ConcurrentHashMap<String, Any>()

    fun <T> withHash(hash: String, action: () -> T): T {
        val lock = locks.computeIfAbsent(hash.lowercase()) { Any() }
        return synchronized(lock) { action() }
    }
}
