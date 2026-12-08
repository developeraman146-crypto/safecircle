package com.safecircle.security

/**
 * DNS policy — the network-level backbone of SafeCircle.
 *
 * SAFETY-CRITICAL. Android's Private DNS (DNS-over-TLS) applies to the whole device:
 * every browser, every app, Wi-Fi and mobile data alike. Pointing it at a family-filter
 * resolver is what makes the protection real rather than cosmetic.
 *
 * Two vendors are offered, both free and account-free:
 *
 *  1. Cloudflare for Families — hostname `family.cloudflare-dns.com`
 *     Blocks malware + adult content. 1.1.1.3 / 1.0.0.3 are its plain-DNS addresses; the
 *     DoT hostname is what Private DNS needs.
 *  2. CleanBrowsing Family Filter — hostname `family-filter-dns.cleanbrowsing.org`
 *     Blocks adult content, mixed-content proxies and known bypasses.
 *
 * Restrictions enforced here:
 *  * only the two audited hostnames are accepted — anything else (including a DNS host
 *    the user might type) is rejected, so the resolver cannot be silently swapped for
 *    an unfiltered one;
 *  * strict mode is mandatory: "opportunistic" would let the OS fall back to plaintext
 *    DNS and silently lose protection.
 *
 * The actual write to Settings is done by [DnsEnforcer] using the documented
 * `Settings.Global` / `PrivateDns` route available to device-owner-free apps via a
 * small, well-commented shim. See [DnsEnforcer] for the exact, testable surface.
 */
enum class FamilyResolver(
    val id: String,
    val hostname: String,
    val labelEn: String,
    val labelBn: String,
    val covers: String,
) {
    CLOUDFLARE_FAMILIES(
        id = "cloudflare_families",
        hostname = "family.cloudflare-dns.com",
        labelEn = "Cloudflare for Families",
        labelBn = "ক্লাউডফ্লেয়ার ফর ফ্যামিলি",
        covers = "Adult content, malware, phishing",
    ),
    CLEANBROWSING_FAMILY(
        id = "cleanbrowsing_family",
        hostname = "family-filter-dns.cleanbrowsing.org",
        labelEn = "CleanBrowsing Family",
        labelBn = "ক্লিনব্রাউজিং ফ্যামিলি",
        covers = "Adult content, proxies, mixed content",
    );

    companion object {
        fun fromId(id: String?): FamilyResolver = entries.firstOrNull { it.id == id } ?: CLOUDFLARE_FAMILIES
        fun fromHostname(h: String?): FamilyResolver? = entries.firstOrNull { it.hostname == h }
        val ALLOWED_HOSTNAMES: Set<String> = entries.map { it.hostname }.toSet()
    }
}

/**
 * What the system currently reports for Private DNS, normalised into something we can
 * reason about. [UNKNOWN] exists because Android gives no guarantee the setting is readable
 * on every OEM; the guardian treats UNKNOWN as "check again later", never as "safe".
 */
sealed interface DnsState {
    data object Off : DnsState
    data object Automatic : DnsState
    data class Hostname(val value: String) : DnsState
    data object Unknown : DnsState

    val isStrict: Boolean get() = this is Hostname
    val isFiltering: Boolean
        get() = this is Hostname && FamilyResolver.ALLOWED_HOSTNAMES.contains(value.lowercase().trimEnd('.'))

    fun describe(): String = when (this) {
        Off -> "Private DNS off"
        Automatic -> "Automatic"
        is Hostname -> "Strict: $value"
        Unknown -> "Unknown"
    }
}

/**
 * Pure policy decisions about DNS, kept free of Android APIs so every rule is unit-tested
 * in app/src/test/java/com/safecircle/DnsPolicyTest.kt.
 */
object DnsPolicy {

    /**
     * The desired DNS state for a protected circle. YouTube Restricted Mode is enforced
     * by the family resolvers themselves (they serve `restrict.youtube.com` for YouTube's
     * domains), and SafeSearch is enforced at the resolver for Google/Bing/DuckDuckGo.
     */
    fun desired(resolver: FamilyResolver): DnsState = DnsState.Hostname(resolver.hostname)

    /** True when the current state matches the desired state exactly. */
    fun isCompliant(current: DnsState, resolver: FamilyResolver): Boolean =
        current is DnsState.Hostname && current.value.lowercase().trimEnd('.') == resolver.hostname

    /**
     * True when the current state is *worse* than nothing-useful, i.e. the user has pointed
     * Private DNS somewhere else on purpose. Reported distinctly in the guardian notification
     * so a buddy can see "DNS was changed" rather than a generic warning.
     */
    fun isTampered(current: DnsState, resolver: FamilyResolver): Boolean =
        current is DnsState.Hostname && !isCompliant(current, resolver)

    /**
     * Validates a hostname an admin might type in a fork. Refuses anything that is not one
     * of the audited resolvers, and refuses IP literals (Private DNS hostnames must be names,
     * and an IP literal usually means someone is trying to route through their own server).
     */
    fun validateHostname(host: String): Boolean {
        val h = host.lowercase().trim().trimEnd('.')
        if (h.isEmpty() || h.length > 253) return false
        if (h.any { !(it.isLetterOrDigit() || it == '.' || it == '-') }) return false
        if (h.split('.').all { it.toIntOrNull() != null }) return false
        return h in FamilyResolver.ALLOWED_HOSTNAMES
    }

    /** Human-readable next step for the guardian screen, never shaming. */
    fun guidance(current: DnsState, resolver: FamilyResolver): Guidance = when {
        isCompliant(current, resolver) -> Guidance.OK
        current is DnsState.Hostname -> Guidance.BUDDY_PIN_TO_FIX
        else -> Guidance.ONE_TAP_FIX
    }

    enum class Guidance { OK, ONE_TAP_FIX, BUDDY_PIN_TO_FIX }
}
