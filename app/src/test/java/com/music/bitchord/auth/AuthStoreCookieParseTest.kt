package com.music.bitchord.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthStoreCookieParseTest {

    @Test
    fun parsesRawHeader() {
        val parsed = AuthStore.parseCookieInput("Cookie: SID=abc; SAPISID=xyz; HSID=123")
        assertNotNull(parsed)
        assertTrue(AuthStore.hasApiSid(parsed!!))
        assertEquals("SID=abc; SAPISID=xyz; HSID=123", parsed)
    }

    @Test
    fun parsesJsonArray() {
        val json = """
            [
              {"domain": ".youtube.com", "name": "SID", "value": "abc"},
              {"domain": ".youtube.com", "name": "__Secure-3PAPISID", "value": "xyz"}
            ]
        """.trimIndent()
        val parsed = AuthStore.parseCookieInput(json)
        assertNotNull(parsed)
        assertTrue(AuthStore.hasApiSid(parsed!!))
        assertEquals("SID=abc; __Secure-3PAPISID=xyz", parsed)
    }

    @Test
    fun parsesJsonObject() {
        val json = """{"SAPISID": "xyz", "SID": "abc"}"""
        val parsed = AuthStore.parseCookieInput(json)
        assertNotNull(parsed)
        assertTrue(AuthStore.hasApiSid(parsed!!))
    }

    @Test
    fun parsesNetscapeCookiesTxt() {
        val netscape = """
            # Netscape HTTP Cookie File
            .youtube.com	TRUE	/	TRUE	1893456000	SAPISID	xyz
            #HttpOnly_.youtube.com	TRUE	/	TRUE	1893456000	HSID	123
        """.trimIndent()
        val parsed = AuthStore.parseCookieInput(netscape)
        assertNotNull(parsed)
        assertTrue(AuthStore.hasApiSid(parsed!!))
        assertEquals("SAPISID=xyz; HSID=123", parsed)
    }

    @Test
    fun rejectsMissingApiSid() {
        assertNull(AuthStore.parseCookieInput("""[{"domain": ".youtube.com", "name": "PREF", "value": "1"}]"""))
    }
}
