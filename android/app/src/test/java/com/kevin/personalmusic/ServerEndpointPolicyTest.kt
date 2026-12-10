package com.kevin.personalmusic

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test

class ServerEndpointPolicyTest {
    @Test
    fun normalizesHttpsOriginAndTrailingSlash() {
        assertEquals("https://desktop.example.ts.net", ServerEndpointPolicy.normalizeBaseUrl("  https://desktop.example.ts.net///  "))
    }

    @Test
    fun rejectsNonHttpsServer() {
        assertRejected("http://desktop.example.ts.net")
    }

    @Test
    fun rejectsCredentialsAndPaths() {
        assertRejected("https://alice:secret@desktop.example.ts.net")
        assertRejected("https://desktop.example.ts.net/music")
        assertRejected("https://desktop.example.ts.net?token=secret")
        assertRejected("https://desktop.example.ts.net/#section")
    }

    @Test
    fun allowsArtworkOnlyOnConfiguredHttpsOrigin() {
        val base = "https://desktop.example.ts.net"
        assertEquals("https://desktop.example.ts.net/library/artwork/id", ServerEndpointPolicy.resolveSameOriginHttps(base, "/library/artwork/id"))
        assertEquals("https://desktop.example.ts.net/library/artwork/id", ServerEndpointPolicy.resolveSameOriginHttps(base, "library/artwork/id"))
        assertNull(ServerEndpointPolicy.resolveSameOriginHttps(base, "https://other.example.ts.net/private"))
        assertNull(ServerEndpointPolicy.resolveSameOriginHttps(base, "http://desktop.example.ts.net/private"))
        assertNull(ServerEndpointPolicy.resolveSameOriginHttps(base, "https://user@desktop.example.ts.net/private"))
        assertNull(ServerEndpointPolicy.resolveSameOriginHttps(base, "https://desktop.example.ts.net/private#fragment"))
    }

    private fun assertRejected(value: String) {
        try {
            ServerEndpointPolicy.normalizeBaseUrl(value)
            fail("Expected URL to be rejected: $value")
        } catch (_: IOException) {
            // Expected: invalid server origins must never be saved.
        }
    }
}
