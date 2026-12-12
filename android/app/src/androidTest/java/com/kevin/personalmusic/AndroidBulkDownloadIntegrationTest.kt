package com.kevin.personalmusic

import android.content.Intent
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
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
            "The first track should be committed before the stop completes",
            stopped.text.toString().contains("saved 1 track of $expectedCount tracks"),
        )

        checkNotNull(device.wait(Until.findObject(By.text("Download all songs · $expectedCount")), 10_000L)) {
            "The whole-library action was not available for retry after the intentional stop."
        }.click()
        checkNotNull(device.wait(Until.findObject(By.textContains("Download all library tracks?")), 5_000L))
        checkNotNull(device.findObjects(By.clazz(Button::class.java)).firstOrNull {
            it.text?.equals("Download all", ignoreCase = true) == true
        }) { "Could not resume Download all." }.click()
        checkNotNull(device.wait(Until.findObject(By.textContains("Saved $expectedCount tracks for offline playback")), 120_000L)) {
            "Resumed Download all did not finish. UI: " +
                device.findObjects(By.clazz(TextView::class.java)).mapNotNull { it.text?.toString()?.takeIf(String::isNotBlank) }.joinToString(" | ")
        }

        val api = ServerApiProvider.create(context)
        val library = api.loadLibrary()
        assertEquals("The backend should still have every imported logical track", expectedCount, library.tracks.size)
        val offlineStore = OfflineStore(context)
        try {
            val accountId = api.savedAccountId()
            val missing = library.tracks.filter { track ->
                offlineStore.localFile(accountId, track.id, track.contentSha256, track.byteSize) == null
            }
            assertTrue("Every downloaded file must have matching size/hash and a manual reference; missing: ${missing.size}", missing.isEmpty())
            val blobFiles = File(context.filesDir, "offline-audio").listFiles().orEmpty().filter { it.extension != "part" }
            assertEquals("Unique audio blobs should deduplicate by verified content", expectedCount, blobFiles.size)
        } finally {
            offlineStore.close()
        }
    }
}
