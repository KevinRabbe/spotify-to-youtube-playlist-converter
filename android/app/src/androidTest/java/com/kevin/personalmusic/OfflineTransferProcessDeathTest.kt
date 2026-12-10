package com.kevin.personalmusic

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import android.os.Process
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** Execute each phase in a distinct instrumentation invocation, force-stopping .qa between them. */
@RunWith(AndroidJUnit4::class)
class OfflineTransferProcessDeathTest {
    private val context by lazy { InstrumentationRegistry.getInstrumentation().targetContext }

    @Test
    fun prepareInterruptedAuthenticatedTransfer() {
        requireDedicatedProcessHarness()
        clearQaAppState(context)
        val audio = fixtureAudio()
        val hash = sha256(audio)
        val (server, api) = newHttpsApi()
        server.use {
            server.enqueue(
                MockResponse()
                    .setHeader("Set-Cookie", "session=process-resume-session; Path=/; Secure; HttpOnly")
                    .setBody("{\"user_id\":\"qa-process-resume-account\"}")
            )
            server.enqueue(
                MockResponse()
                    .setBody(okio.Buffer().write(audio))
                    .setSocketPolicy(SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY)
            )
            try {
                val accountId = api.login("synthetic-user", "synthetic-password")
                assertEquals("qa-process-resume-account", accountId)
                val part = partFile(hash).apply { parentFile?.mkdirs(); delete() }
                val track = Track("process-resume-track", "Process resume fixture", "QA", "QA", 1, "", hash, audio.size.toLong(), false)
                val failure = runCatching { api.downloadTrack(track, part) }.exceptionOrNull()
                assertTrue("The deliberately truncated response must fail with I/O: $failure", failure is IOException)
                val prefix = part.readBytes()
                assertTrue("The interrupted transfer must leave a durable non-empty prefix", prefix.isNotEmpty())
                assertTrue("The prefix must be incomplete", prefix.size < audio.size)
                assertArrayEquals(audio.copyOfRange(0, prefix.size), prefix)

                val login = server.takeRequest()
                assertEquals("/auth/login", login.path)
                val transfer = server.takeRequest()
                assertEquals("/library/song/${track.id}", transfer.path)
                assertEquals("session=process-resume-session", transfer.getHeader("Cookie"))
                assertEquals(null, transfer.getHeader("Range"))

                context.getSharedPreferences("qa_transfer_process_death", android.content.Context.MODE_PRIVATE)
                    .edit().putString("account_id", accountId).putString("sha256", hash).putInt("expected_size", audio.size)
                    .putString("track_id", track.id).putInt("prefix_size", prefix.size)
                    .putInt("prepared_pid", Process.myPid()).commit()
            } finally {
                // Keep the synthetic encrypted session to verify its persistence in phase two.
            }
        }
    }

    @Test
    fun resumeAuthenticatedTransferAfterProcessDeath() {
        requireDedicatedProcessHarness()
        val state = context.getSharedPreferences("qa_transfer_process_death", android.content.Context.MODE_PRIVATE)
        val hash = state.getString("sha256", "").orEmpty()
        val accountId = state.getString("account_id", "").orEmpty()
        val expectedSize = state.getInt("expected_size", 0)
        val trackId = state.getString("track_id", "").orEmpty()
        val prefixSize = state.getInt("prefix_size", 0)
        val preparedPid = state.getInt("prepared_pid", -1)
        assertTrue("Phase one must persist the synthetic transfer manifest", hash.matches(Regex("[0-9a-f]{64}")))
        assertTrue(accountId.isNotBlank() && expectedSize > 0 && prefixSize in 1 until expectedSize && trackId.isNotBlank())
        assertTrue("The QA target app must be restarted between phases", preparedPid > 0 && preparedPid != Process.myPid())

        val audio = fixtureAudio()
        assertEquals(expectedSize, audio.size)
        assertEquals(hash, sha256(audio))
        val part = partFile(hash)
        assertEquals("The partial file must survive app process death", prefixSize.toLong(), part.length())
        assertArrayEquals(audio.copyOfRange(0, prefixSize), part.readBytes())

        val (server, api) = newHttpsApi()
        server.use {
            server.enqueue(
                MockResponse()
                    .setResponseCode(206)
                    .setHeader("Content-Range", "bytes $prefixSize-${audio.lastIndex}/${audio.size}")
                    .setBody(okio.Buffer().write(audio, prefixSize, audio.size - prefixSize))
            )
            try {
                val secureUrl = "${api.serverUrl()}/api/library"
                assertEquals(
                    "The encrypted session cookie must still be readable after restart",
                    "session=process-resume-session",
                    api.cookieHeaderFor(secureUrl),
                )
                val track = Track(trackId, "Process resume fixture", "QA", "QA", 1, "", hash, expectedSize.toLong(), false)
                val store = OfflineStore(context)
                try {
                    val finalFile = store.download(api, accountId, track)
                    val complete = finalFile.readBytes()
                    assertArrayEquals("OfflineStore must resume and finalize the exact source", audio, complete)
                    assertEquals(hash, sha256(complete))
                    assertEquals("The finalized file must be referenced by the account's offline library", finalFile,
                        store.localFile(accountId, trackId, hash, expectedSize.toLong()))
                    assertTrue("Verified finalization should consume the partial file", !part.exists())
                } finally {
                    store.close()
                }

                val request = server.takeRequest()
                assertEquals("/library/song/$trackId", request.path)
                assertEquals("bytes=$prefixSize-", request.getHeader("Range"))
                assertEquals("session=process-resume-session", request.getHeader("Cookie"))
            } finally {
                api.cookieJar.clear()
                clearQaAppState(context)
            }
        }
    }

    private fun newHttpsApi(): Pair<MockWebServer, ServerApi> {
        val certificate = HeldCertificate.Builder()
            .addSubjectAlternativeName("localhost")
            .addSubjectAlternativeName("127.0.0.1")
            .build()
        val serverCertificates = HandshakeCertificates.Builder().heldCertificate(certificate).build()
        val trustedCertificates = HandshakeCertificates.Builder().addTrustedCertificate(certificate.certificate).build()
        val server = MockWebServer().apply {
            useHttps(serverCertificates.sslSocketFactory(), false)
            start()
        }
        val api = ServerApi(context) { builder ->
            builder.sslSocketFactory(trustedCertificates.sslSocketFactory(), trustedCertificates.trustManager)
        }
        api.setServerUrl(server.url("/").toString().trimEnd('/'))
        return server to api
    }

    private fun partFile(hash: String) = File(File(context.filesDir, "offline-audio"), "$hash.part")

    private fun fixtureAudio(): ByteArray = ByteArray(96 * 1024) { index -> ((index * 17 + 3) % 251).toByte() }

    private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
        .digest(bytes).joinToString("") { "%02x".format(it) }

    private fun requireDedicatedProcessHarness() {
        assumeTrue(
            "Run through verify_transfer_process_death.ps1 so each phase has a real process boundary",
            InstrumentationRegistry.getArguments().getString("processDeathTransfer") == "true",
        )
    }
}
