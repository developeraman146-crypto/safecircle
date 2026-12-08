package com.safecircle

import com.safecircle.security.DnsPolicy
import com.safecircle.security.DnsState
import com.safecircle.security.FamilyResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * DNS policy tests.
 *
 * These pin down two guarantees:
 *   1. Only the two audited family resolvers can ever be "compliant". A user (or malware)
 *      cannot point Private DNS at a custom server and have SafeCircle call it protected.
 *   2. Tampering is detected and surfaced distinctly from "off".
 */
class DnsPolicyTest {

    private val cf = FamilyResolver.CLOUDFLARE_FAMILIES
    private val cb = FamilyResolver.CLEANBROWSING_FAMILY

    @Test
    fun `desired state is the resolver hostname`() {
        assertEquals(DnsState.Hostname(cf.hostname), DnsPolicy.desired(cf))
    }

    @Test
    fun `compliant only when the hostname matches exactly`() {
        assertTrue(DnsPolicy.isCompliant(DnsState.Hostname("family.cloudflare-dns.com"), cf))
        assertTrue(DnsPolicy.isCompliant(DnsState.Hostname("FAMILY.CLOUDFLARE-DNS.COM"), cf))
        assertTrue(DnsPolicy.isCompliant(DnsState.Hostname("family.cloudflare-dns.com."), cf))
        assertFalse(DnsPolicy.isCompliant(DnsState.Hostname("dns.google"), cf))
        assertFalse(DnsPolicy.isCompliant(DnsState.Off, cf))
        assertFalse(DnsPolicy.isCompliant(DnsState.Automatic, cf))
        assertFalse(DnsPolicy.isCompliant(DnsState.Unknown, cf))
    }

    @Test
    fun `switching resolvers is detected`() {
        assertTrue(DnsPolicy.isCompliant(DnsState.Hostname(cb.hostname), cb))
        assertFalse(DnsPolicy.isCompliant(DnsState.Hostname(cb.hostname), cf))
        assertTrue(DnsPolicy.isTampered(DnsState.Hostname(cb.hostname), cf))
    }

    @Test
    fun `allowlist contains exactly the two audited resolvers`() {
        assertEquals(2, FamilyResolver.ALLOWED_HOSTNAMES.size)
        assertTrue(FamilyResolver.ALLOWED_HOSTNAMES.contains("family.cloudflare-dns.com"))
        assertTrue(FamilyResolver.ALLOWED_HOSTNAMES.contains("family-filter-dns.cleanbrowsing.org"))
    }

    @Test
    fun `hostname validation rejects IP literals and custom servers`() {
        assertTrue(DnsPolicy.validateHostname("family.cloudflare-dns.com"))
        assertFalse("IP literals are refused", DnsPolicy.validateHostname("1.1.1.3"))
        assertFalse("custom DNS is refused", DnsPolicy.validateHostname("dns.google"))
        assertFalse(DnsPolicy.validateHostname("my-own-server.example.com"))
        assertFalse(DnsPolicy.validateHostname(""))
        assertFalse(DnsPolicy.validateHostname("family.cloudflare-dns.com.evil.net"))
    }

    @Test
    fun `guidance never tells the user to disable protection`() {
        assertEquals(DnsPolicy.Guidance.OK, DnsPolicy.guidance(DnsState.Hostname(cf.hostname), cf))
        assertEquals(DnsPolicy.Guidance.ONE_TAP_FIX, DnsPolicy.guidance(DnsState.Off, cf))
        assertEquals(DnsPolicy.Guidance.ONE_TAP_FIX, DnsPolicy.guidance(DnsState.Automatic, cf))
        assertEquals(
            DnsPolicy.Guidance.BUDDY_PIN_TO_FIX,
            DnsPolicy.guidance(DnsState.Hostname("dns.google"), cf),
        )
    }

    @Test
    fun `unknown is never treated as safe`() {
        assertFalse(DnsState.Unknown.isFiltering)
        assertFalse(DnsPolicy.isCompliant(DnsState.Unknown, cf))
    }
}
