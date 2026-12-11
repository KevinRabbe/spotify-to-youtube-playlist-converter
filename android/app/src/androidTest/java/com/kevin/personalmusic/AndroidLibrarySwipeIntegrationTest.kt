package com.kevin.personalmusic

import android.content.Intent
import android.widget.Button
import android.widget.EditText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import androidx.test.uiautomator.onElement
import androidx.test.uiautomator.textAsString
import androidx.test.uiautomator.uiAutomator
import androidx.test.uiautomator.watcher.PermissionDialog
import okhttp3.tls.HandshakeCertificates
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.security.cert.CertificateFactory
import javax.net.ssl.HttpsURLConnection

/** Verifies mobile Library swipes against a disposable HTTPS FastAPI library. */
@RunWith(AndroidJUnit4::class)
class AndroidLibrarySwipeIntegrationTest {
    private val context by lazy { InstrumentationRegistry.getInstrumentation().targetContext }
    private var previousSocketFactory: javax.net.ssl.SSLSocketFactory? = null

    @Before
    fun requireIsolatedBackend() {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue("Run with verify_fastapi_android_integration.ps1", args.getString("integrationBaseUrl").orEmpty().isNotBlank())
    }

    @After
    fun restoreSocketFactory() {
        previousSocketFactory?.let(HttpsURLConnection::setDefaultSSLSocketFactory)
        ServerApiProvider.useTestClientConfigurer(null)
    }

    @Test
    fun rightSwipeTogglesFavoriteAndLeftSwipeConfirmsLibraryRemoval() = uiAutomator {
        val args = InstrumentationRegistry.getArguments()
        val certificateDer = android.util.Base64.decode(args.getString("integrationCertificateBase64"), android.util.Base64.DEFAULT)
        val certificate = CertificateFactory.getInstance("X.509")
            .generateCertificate(ByteArrayInputStream(certificateDer)) as java.security.cert.X509Certificate
        val trusted = HandshakeCertificates.Builder().addTrustedCertificate(certificate).build()
        previousSocketFactory = HttpsURLConnection.getDefaultSSLSocketFactory()
        HttpsURLConnection.setDefaultSSLSocketFactory(trusted.sslSocketFactory())
        ServerApiProvider.useTestClientConfigurer { builder ->
            builder.sslSocketFactory(trusted.sslSocketFactory(), trusted.trustManager)
        }

        clearQaAppState(context)
        wakeAndUnlockUncredentialedDevice(context, device)
        device.pressHome()
        watchFor(PermissionDialog) { clickAllow() }
        startActivityIntent(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        val fields = checkNotNull(device.wait(Until.findObjects(By.clazz(EditText::class.java)), 10_000L)) {
            "The app did not show its sign-in form."
        }
        assertEquals(3, fields.size)
        fields[0].text = args.getString("integrationBaseUrl").orEmpty()
        fields[1].text = args.getString("integrationUsername").orEmpty()
        fields[2].text = args.getString("integrationPassword").orEmpty()
        onElement { textAsString() == "Connect and sign in" }.click()
        checkNotNull(device.wait(Until.findObject(By.textContains("Signed in · 1 track")), 10_000L)) {
            "The app did not load the synthetic track."
        }
        onElement { contentDescription == "Library" }.click()

        val title = checkNotNull(device.wait(Until.findObject(By.descContains("AVD FastAPI fixture")), 10_000L)) {
            "The Library did not render the synthetic track."
        }
        device.swipe(title.visibleBounds.centerX(), title.visibleBounds.centerY(), (title.visibleBounds.centerX() + device.displayWidth / 2).coerceAtMost(device.displayWidth - 8), title.visibleBounds.centerY(), 18)
        checkNotNull(device.wait(Until.findObject(By.textContains("Added AVD FastAPI fixture to favorites")), 5_000L)) {
            "Swiping right did not add the track to favorites."
        }
        val api = ServerApiProvider.create(context)
        var fixture = api.loadLibrary().tracks.single()
        assertTrue("The favorite must persist through the authenticated server API", fixture.favorite)

        val favoritedRow = checkNotNull(device.wait(Until.findObject(By.descContains("AVD FastAPI fixture")), 5_000L))
        device.swipe(
            favoritedRow.visibleBounds.centerX(), favoritedRow.visibleBounds.centerY(),
            (favoritedRow.visibleBounds.centerX() + device.displayWidth / 2).coerceAtMost(device.displayWidth - 8),
            favoritedRow.visibleBounds.centerY(), 18,
        )
        checkNotNull(device.wait(Until.findObject(By.textContains("Removed AVD FastAPI fixture from favorites")), 5_000L)) {
            "Repeating the right-swipe gesture did not remove the favorite."
        }
        fixture = api.loadLibrary().tracks.single()
        assertEquals("The favorite toggle should be reversible", false, fixture.favorite)

        checkNotNull(device.wait(Until.findObject(By.textContains("Download all tracks")), 5_000L)) {
            "The Library did not show its Download all button."
        }.click()
        checkNotNull(device.wait(Until.findObject(By.textContains("Download all library tracks?")), 5_000L)) {
            "Download all did not explain the bulk download before starting."
        }
        val confirmDownload = device.findObjects(By.clazz(Button::class.java))
            .firstOrNull { it.text?.equals("Download all", ignoreCase = true) == true }
        checkNotNull(confirmDownload) { "Could not find the Download all confirmation button." }.click()
        checkNotNull(device.wait(Until.findObject(By.textContains("Saved 1 track for offline playback")), 20_000L)) {
            "The Download all action did not finish saving the synthetic track."
        }
        fixture = api.loadLibrary().tracks.single()
        val offlineStore = OfflineStore(context)
        try {
            assertNotNull(
                "Download all should publish a hash-verified manual offline reference",
                offlineStore.localFile(api.savedAccountId(), fixture.id, fixture.contentSha256, fixture.byteSize),
            )

            val libraryRow = checkNotNull(device.wait(Until.findObject(By.descContains("AVD FastAPI fixture")), 5_000L))
            device.swipe(libraryRow.visibleBounds.centerX(), libraryRow.visibleBounds.centerY(), 8, libraryRow.visibleBounds.centerY(), 18)
            checkNotNull(device.wait(Until.findObject(By.textContains("Remove AVD FastAPI fixture from your library?")), 5_000L)) {
                "Swiping left did not ask for confirmation."
            }
            assertTrue("Removal confirmation must state that server audio is kept", device.findObjects(By.textContains("server’s audio file is kept")).isNotEmpty())
            val removeButton = device.findObjects(By.clazz(Button::class.java))
                .firstOrNull { it.text?.equals("Remove from library", ignoreCase = true) == true }
            checkNotNull(removeButton) {
                "Could not find the positive removal button. Visible buttons: " +
                    device.findObjects(By.clazz(Button::class.java)).mapNotNull { it.text?.toString() }.joinToString(" | ")
            }.click()
            checkNotNull(device.wait(Until.findObject(By.textContains("Removed AVD FastAPI fixture from your library")), 10_000L)) {
                "The confirmed removal did not finish."
            }
            assertTrue("The isolated server library should no longer contain the removed item", api.loadLibrary().tracks.isEmpty())
            assertTrue("The app should finish the refreshed empty-library state", device.findObjects(By.text("Your library is empty")).isNotEmpty())
            assertNull(
                "Removing the library item should also release this device's offline copy",
                offlineStore.localFile(api.savedAccountId(), fixture.id, fixture.contentSha256, fixture.byteSize),
            )
        } finally {
            offlineStore.close()
        }
    }
}
