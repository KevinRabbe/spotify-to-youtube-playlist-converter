package com.kevin.personalmusic

import android.content.ContentValues
import android.os.Process
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File

/** Run prepareCrashWindow and recoverAfterExternalProcessDeath as separate am-instrument invocations. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class OfflineProcessDeathTest {
    @Test
    fun prepareCrashWindow() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        clearQaAppState(context)
        val directory = File(context.filesDir, "offline-audio").apply { mkdirs() }
        val orphanHash = "d".repeat(64)
        val referencedHash = "e".repeat(64)
        File(directory, orphanHash).writeBytes(byteArrayOf(10, 11, 12))
        File(directory, "$orphanHash.part").writeBytes(byteArrayOf(13, 14))
        val referencedFile = File(directory, referencedHash).apply { writeBytes(byteArrayOf(15, 16, 17)) }

        OfflineStore(context).use { store ->
            val reference = ContentValues().apply {
                put("account_id", "process-recovery-account"); put("track_id", "referenced-track")
                put("sha256", referencedHash); put("byte_size", referencedFile.length())
                put("source_type", "manual"); put("source_id", "referenced-track")
            }
            assertTrue(store.writableDatabase.insert("offline_track_refs", null, reference) != -1L)
        }
        context.getSharedPreferences("qa_crash_test", android.content.Context.MODE_PRIVATE).edit()
            .putInt("prepared_pid", Process.myPid()).commit()
    }

    @Test
    fun recoverAfterExternalProcessDeath() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val preparedPid = context.getSharedPreferences("qa_crash_test", android.content.Context.MODE_PRIVATE)
            .getInt("prepared_pid", -1)
        assertTrue("The crash-window preparation must run first", preparedPid > 0)
        if (InstrumentationRegistry.getArguments().getString("requireProcessRestart") == "true") {
            assertNotEquals("The QA target app must have restarted in a new process", preparedPid, Process.myPid())
        }

        val directory = File(context.filesDir, "offline-audio")
        val orphanHash = "d".repeat(64)
        val referencedHash = "e".repeat(64)
        val orphan = File(directory, orphanHash)
        val partial = File(directory, "$orphanHash.part")
        val referenced = File(directory, referencedHash)
        OfflineStore(context).use { store ->
            assertEquals(1, store.reconcileUnreferencedBlobs())
        }
        assertTrue("Orphan finalized blob should be collected after process death", !orphan.exists())
        assertTrue("Interrupted .part file should remain resumable", partial.exists())
        assertTrue("Referenced finalized content should be retained", referenced.exists())
    }
}
