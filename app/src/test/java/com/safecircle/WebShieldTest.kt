package com.safecircle

import com.safecircle.security.WebShield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Website-block matching tests.
 *
 * These matter because the opposite error is common and dangerous: a naive `contains()`
 * check blocks `notexample.com` when the user added `example.com`, and fails to block
 * `sub.example.com` when the user expected a whole-domain block. Both are specified here.
 */
class WebShieldTest {

    private fun shield(vararg domains: String): WebShield = WebShield(domains.toList())

    @Test
    fun `exact host is blocked`() {
        assertTrue(shield("example.com").isBlocked("https://example.com/page"))
    }

    @Test
    fun `subdomains are blocked`() {
        val s = shield("example.com")
        assertTrue(s.isBlocked("https://www.example.com"))
        assertTrue(s.isBlocked("https://cdn.images.example.com/x.png"))
    }

    @Test
    fun `lookalike domains are not blocked`() {
        val s = shield("example.com")
        assertFalse(s.isBlocked("https://notexample.com"))
        assertFalse(s.isBlocked("https://example.com.evil.net"))
        assertFalse(s.isBlocked("https://example.co"))
    }

    @Test
    fun `www and case and trailing dot are normalised`() {
        val s = shield("WWW.Example.COM.")
        assertTrue(s.isBlocked("https://example.com"))
        assertTrue(s.isBlocked("https://WWW.EXAMPLE.COM."))
    }

    @Test
    fun `empty list blocks nothing`() {
        val s = shield()
        assertTrue(s.isEmpty)
        assertFalse(s.isBlocked("https://anything.example"))
    }

    @Test
    fun `garbage input is not blocked and does not throw`() {
        val s = shield("example.com")
        assertFalse(s.isBlocked(""))
        assertFalse(s.isBlocked("not a url at all"))
        assertFalse(s.isBlocked("://"))
    }

    @Test
    fun `safe search parameters are forced`() {
        assertEquals(
            "https://www.google.com/search?q=test&safe=active",
            WebShield.withSafeSearch("https://www.google.com/search?q=test"),
        )
        assertEquals(
            "https://www.bing.com/search?q=x&adlt=strict",
            WebShield.withSafeSearch("https://www.bing.com/search?q=x"),
        )
        assertEquals(
            "https://duckduckgo.com/?q=x&kp=1",
            WebShield.withSafeSearch("https://duckduckgo.com/?q=x"),
        )
        // An already-safe URL is untouched (no duplicate parameters).
        assertEquals(
            "https://www.google.com/search?q=x&safe=active",
            WebShield.withSafeSearch("https://www.google.com/search?q=x&safe=active"),
        )
    }

    @Test
    fun `host extraction handles schemes and bare hosts`() {
        assertEquals("example.com", WebShield.hostOf("https://example.com/path"))
        assertEquals("example.com", WebShield.hostOf("example.com/path"))
        assertEquals("example.com", WebShield.hostOf("HTTPS://Example.COM"))
    }
}
