package com.kevin.personalmusic

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineBlobLocksTest {
    @Test
    fun sameContentHashSerializesBlobOperations() {
        val executor = Executors.newFixedThreadPool(8)
        val active = AtomicInteger()
        val maximum = AtomicInteger()
        try {
            val jobs = (1..32).map {
                executor.submit {
                    OfflineBlobLocks.withHash("A".repeat(64)) {
                        val now = active.incrementAndGet()
                        maximum.updateAndGet { previous -> maxOf(previous, now) }
                        Thread.sleep(2)
                        active.decrementAndGet()
                    }
                }
            }
            jobs.forEach { it.get(5, TimeUnit.SECONDS) }
            assertEquals(1, maximum.get())
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun differentContentHashesCanProceedIndependently() {
        val executor = Executors.newFixedThreadPool(2)
        val bothInside = CountDownLatch(2)
        try {
            val jobs = listOf("a".repeat(64), "b".repeat(64)).map { hash ->
                executor.submit {
                    OfflineBlobLocks.withHash(hash) {
                        bothInside.countDown()
                        assertTrue("Different blob hashes unexpectedly blocked one another.", bothInside.await(2, TimeUnit.SECONDS))
                    }
                }
            }
            jobs.forEach { it.get(3, TimeUnit.SECONDS) }
        } finally {
            executor.shutdownNow()
        }
    }
}
