package com.kevin.personalmusic

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineRecoveryTest {
    @Test
    fun recoveryRemovesOnlyUnreferencedFinalHashBlobsAndKeepsPartialFiles() {
        val referenced = "A".repeat(64)
        val orphan = "b".repeat(64)

        assertEquals(
            listOf(orphan),
            OfflineBlobRecoveryPolicy.orphanBlobNames(
                listOf(referenced, orphan, "$orphan.part", "cover.jpg", "bad-hash"),
                setOf(referenced.lowercase()),
            ),
        )
    }

    @Test
    fun accountSyncSerializesSyncAndSelectionMutationForSameAccount() {
        val executor = Executors.newFixedThreadPool(2)
        val entered = CountDownLatch(1)
        val mutationAttempting = CountDownLatch(1)
        val mutationEntered = CountDownLatch(1)
        val releaseSync = CountDownLatch(1)
        try {
            val sync = executor.submit {
                OfflineSyncLocks.withAccount("owner") {
                    entered.countDown()
                    assertTrue(releaseSync.await(2, TimeUnit.SECONDS))
                }
            }
            assertTrue(entered.await(2, TimeUnit.SECONDS))
            val mutation = executor.submit {
                mutationAttempting.countDown()
                OfflineSyncLocks.withAccount("owner") { mutationEntered.countDown() }
            }
            assertTrue(mutationAttempting.await(2, TimeUnit.SECONDS))
            assertFalse("Playlist changes must wait until the current account sync finishes.", mutationEntered.await(100, TimeUnit.MILLISECONDS))
            releaseSync.countDown()
            sync.get(3, TimeUnit.SECONDS)
            mutation.get(3, TimeUnit.SECONDS)
            assertEquals(0L, mutationEntered.getCount())
        } finally {
            releaseSync.countDown()
            executor.shutdownNow()
        }
    }

    @Test
    fun differentAccountsCanSynchronizeIndependently() {
        val executor = Executors.newFixedThreadPool(2)
        val bothInside = CountDownLatch(2)
        try {
            val jobs = listOf("owner-a", "owner-b").map { account ->
                executor.submit {
                    OfflineSyncLocks.withAccount(account) {
                        bothInside.countDown()
                        assertTrue("Unrelated account synchronization unexpectedly blocked.", bothInside.await(2, TimeUnit.SECONDS))
                    }
                }
            }
            jobs.forEach { it.get(3, TimeUnit.SECONDS) }
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun blankAccountCannotEnterSynchronizationLock() {
        assertTrue(runCatching { OfflineSyncLocks.withAccount(" ") { Unit } }.isFailure)
    }
}
