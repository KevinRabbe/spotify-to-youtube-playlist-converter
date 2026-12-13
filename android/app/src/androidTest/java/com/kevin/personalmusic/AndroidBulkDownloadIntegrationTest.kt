package com.kevin.personalmusic

import android.content.Intent
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import androidx.test.uiautomator.uiAutomator
import okhttp3.tls.HandshakeCertificates
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.security.cert.CertificateFactory
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.HttpsURLConnection

/** Exercises a real 100-track Download all, a controlled pause, and idempotent resume on a disposable HTTPS server. */
@RunWith(AndroidJUnit4::class)
class AndroidBulkDownloadIntegrationTest {
    private val context by lazy { InstrumentationRegistry.getInstrumentation().targetContext }
    private var previousSocketFactory: javax.net.ssl.SSLSocketFactory? = null
    private val releaseFirstDownload = CountDownLatch(1)

    @Before
    fun requireIsolatedBackend() {
        assumeTrue(
            "Run with verify_fastapi_android_integration.ps1 -BulkDownloadTrackCount 100",
            InstrumentationRegistry.getArguments().getString("integrationBaseUrl").orEmpty().isNotBlank(),
        )
    }

    @After
    fun restoreSocketFactory() {
        releaseFirstDownload.countDown()
        previousSocketFactory?.let(HttpsURLConnection::setDefaultSSLSocketFactory)
        ServerApiProvider.useTestClientConfigurer(null)
    }

    @Test
    fun downloadAllOneHundredTracksCanStopAfterCurrentAndResumeWithoutCorruption() = uiAutomator {
        val args = InstrumentationRegistry.getArguments()
        val expectedCount = args.getString("integrationExpectedTrackCount")?.toIntOrNull() ?: 100
        assertTrue("The bulk harness must exercise at least 100 tracks", expectedCount >= 100)
        val certificateDer = android.util.Base64.decode(
            args.getString("integrationCertificateBase64"), android.util.Base64.DEFAULT,
        )
        val certificate = CertificateFactory.getInstance("X.509")
            .generateCertificate(ByteArrayInputStream(certificateDer)) as java.security.cert.X509Certificate
        val trusted = HandshakeCertificates.Builder().addTrustedCertificate(certificate).build()
        previousSocketFactory = HttpsURLConnection.getDefaultSSLSocketFactory()
        HttpsURLConnection.setDefaultSSLSocketFactory(trusted.sslSocketFactory())
        val firstDownloadHeld = AtomicBoolean(false)
        val downloadRequestReached = CountDownLatch(1)
        ServerApiProvider.useTestClientConfigurer { builder ->
            builder.sslSocketFactory(trusted.sslSocketFactory(), trusted.trustManager)
            builder.addInterceptor { chain ->
                if (chain.request().url.encodedPath.startsWith("/library/song/") && firstDownloadHeld.compareAndSet(false, true)) {
                    downloadRequestReached.countDown()
                    if (!releaseFirstDownload.await(30, TimeUnit.SECONDS)) {
                        throw IOException("Timed out waiting for the UI test to release the first synthetic audio response.")
                    }
                }
                chain.proceed(chain.request())
            }
        }

        clearQaAppState(context)
        wakeAndUnlockUncredentialedDevice(context, device)
        device.pressHome()
        startActivityIntent(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        val fields = checkNotNull(device.wait(Until.findObjects(By.clazz(EditText::class.java)), 10_000L)) {
            "The app did not show its sign-in form."
        }
        assertEquals(3, fields.size)
        fields[0].text = args.getString("integrationBaseUrl").orEmpty()
        fields[1].text = args.getString("integrationUsername").orEmpty()
        fields[2].text = args.getString("integrationPassword").orEmpty()
        device.findObject(By.text("Connect and sign in")).click()
        checkNotNull(device.wait(Until.findObject(By.textContains("Signed in · $expectedCount tracks")), 30_000L)) {
            "The app did not load the complete synthetic bulk library."
        }
        val api = ServerApiProvider.create(context)
        val realTracks = api.loadLibrary().tracks.sortedBy { it.title.lowercase() }
        assertEquals("The API should expose all synthetic tracks", expectedCount, realTracks.size)
        val alreadySaved = realTracks.first()
        val missingManifest = realTracks.last()
        val scopedTracks = realTracks.map { track ->
            if (track.id == missingManifest.id) track.copy(contentSha256 = "", byteSize = 0L) else track
        }
        val offlineStore = OfflineStore(context)
        // Seed an existing verified download before the controlled network
        // gate is used by the app's first new bulk-transfer request.
        firstDownloadHeld.set(true)
        offlineStore.download(api, api.savedAccountId(), alreadySaved)
        firstDownloadHeld.set(false)
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                .filterIsInstance<MainActivity>().single()
            MainActivity::class.java.getDeclaredField("tracks").apply { isAccessible = true }.set(activity, scopedTracks)
        }
        checkNotNull(device.wait(Until.findObject(By.desc("Downloads")), 10_000L)) {
            "The app did not expose its Downloads destination."
        }.click()

        val start = checkNotNull(device.wait(Until.findObject(By.text("Download all songs · $expectedCount")), 10_000L)) {
            "Downloads did not show the prominent whole-library action."
        }
        start.click()
        checkNotNull(device.wait(Until.findObject(By.textContains("Download all library tracks?")), 5_000L)) {
            "Download all did not show the preflight confirmation."
        }
        checkNotNull(device.findObject(By.textContains("Selected: $expectedCount tracks"))) {
            "The bulk preflight did not report the complete track count."
        }
        checkNotNull(device.findObject(By.textContains("eligible: ${expectedCount - 1} tracks"))) {
            "The bulk preflight did not exclude the missing-manifest track."
        }
        checkNotNull(device.findObject(By.textContains("already verified: 1 track"))) {
            "The bulk preflight did not recognize the existing verified local track."
        }
        checkNotNull(device.findObject(By.textContains("skipped without verified manifest: 1 track"))) {
            "The bulk preflight did not disclose the missing-manifest item."
        }
        checkNotNull(device.findObjects(By.clazz(Button::class.java)).firstOrNull {
            it.text?.equals("Download all", ignoreCase = true) == true
        }) { "Could not confirm Download all." }.click()

        assertTrue("The first media transfer did not reach the controllable test gate", downloadRequestReached.await(30, TimeUnit.SECONDS))
        checkNotNull(device.wait(Until.findObject(By.text("Stop after current track")), 10_000L)) {
            "The active batch did not expose its stop-after-current-track control."
        }.click()
        releaseFirstDownload.countDown()
        val stopped = checkNotNull(device.wait(Until.findObject(By.textContains("Stopped after the current track")), 30_000L)) {
            "The batch did not stop cleanly after its current verified file. UI: " +
                device.findObjects(By.clazz(TextView::class.java)).mapNotNull { it.text?.toString()?.takeIf(String::isNotBlank) }.joinToString(" | ")
        }
        assertTrue(
            "The preexisting and current track should be committed before the stop completes",
            stopped.text.toString().contains("saved 2 tracks of $expectedCount tracks"),
        )

        checkNotNull(device.wait(Until.findObject(By.text("Download all songs · $expectedCount")), 10_000L)) {
            "The whole-library action was not available for retry after the intentional stop."
        }.click()
        checkNotNull(device.wait(Until.findObject(By.textContains("Download all library tracks?")), 5_000L))
        checkNotNull(device.findObjects(By.clazz(Button::class.java)).firstOrNull {
            it.text?.equals("Download all", ignoreCase = true) == true
        }) { "Could not resume Download all." }.click()
        val partialSaved = checkNotNull(device.wait(Until.findObject(By.textContains("Saved ${expectedCount - 1} tracks of $expectedCount tracks in library")), 180_000L)) {
            "Download all did not complete eligible tracks while disclosing the missing manifest. UI: " +
                device.findObjects(By.clazz(TextView::class.java)).mapNotNull { it.text?.toString()?.takeIf(String::isNotBlank) }.joinToString(" | ")
        }
        assertTrue("The missing manifest should be reported as skipped", partialSaved.text.toString().contains("skipped because the server has no verified audio manifest"))

        val library = api.loadLibrary()
        assertEquals("The backend should still have every imported logical track", expectedCount, library.tracks.size)
        try {
            val accountId = api.savedAccountId()
            val missing = library.tracks.filter { track ->
                offlineStore.localFile(accountId, track.id, track.contentSha256, track.byteSize) == null
            }
            assertEquals("Only the missing-manifest item should not yet be offline", listOf(missingManifest.id), missing.map { it.id })
            assertNotNull("The existing local track must remain verified", offlineStore.localFile(accountId, alreadySaved.id, alreadySaved.contentSha256, alreadySaved.byteSize))

            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                val activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                    .filterIsInstance<MainActivity>().single()
                MainActivity::class.java.getDeclaredField("tracks").apply { isAccessible = true }.set(activity, realTracks)
                MainActivity::class.java.getDeclaredMethod("renderDestination", String::class.java).apply { isAccessible = true }
                    .invoke(activity, "downloads")
            }
            checkNotNull(device.wait(Until.findObject(By.text("Download all songs · $expectedCount")), 10_000L)) {
                "Download all was unavailable after the manifest list was refreshed."
            }.click()
            checkNotNull(device.wait(Until.findObject(By.textContains("Download all library tracks?")), 5_000L))
            checkNotNull(device.findObject(By.textContains("already verified: ${expectedCount - 1} tracks"))) {
                "The refreshed preflight did not recognize the completed local files."
            }
            checkNotNull(device.findObjects(By.clazz(Button::class.java)).firstOrNull {
                it.text?.equals("Download all", ignoreCase = true) == true
            }) { "Could not start the final retry for the missing-manifest track." }.click()
            checkNotNull(device.wait(Until.findObject(By.textContains("Saved $expectedCount tracks for offline playback")), 60_000L)) {
                "The final retry did not save the now-valid track. UI: " +
                    device.findObjects(By.clazz(TextView::class.java)).mapNotNull { it.text?.toString()?.takeIf(String::isNotBlank) }.joinToString(" | ")
            }

            val finalLibrary = api.loadLibrary()
            val stillMissing = finalLibrary.tracks.filter { track ->
                offlineStore.localFile(accountId, track.id, track.contentSha256, track.byteSize) == null
            }
            assertTrue("Every downloaded file must match its hash and size and have a manual reference; missing: ${stillMissing.size}", stillMissing.isEmpty())
            val blobFiles = File(context.filesDir, "offline-audio").listFiles().orEmpty().filter { it.extension != "part" }
            assertEquals("Unique audio blobs should deduplicate by verified content", expectedCount, blobFiles.size)
        } finally {
            offlineStore.close()
        }
    }
}
