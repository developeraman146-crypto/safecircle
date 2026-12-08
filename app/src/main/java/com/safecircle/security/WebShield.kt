package com.safecircle.security

import com.safecircle.data.RulesStore

/**
 * Website blocker.
 *
 * TWO LAYERS, and it is important to be honest about each:
 *
 *  1. **System-wide, by the resolver.** The family resolver behind Private DNS already blocks
 *     known adult, gambling, phishing and malware domains for every app. That is the layer a
 *     user cannot accidentally switch off, and it is not this class's job.
 *  2. **The user's own extra list.** A domain the user adds (a specific site that keeps
 *     appearing, or one the resolver misses) is matched here. Android does not let a normal
 *     app intercept another app's web traffic, so this class is used by
 *     [com.safecircle.ui.WebShieldView] — an optional in-app browser that also enforces
 *     SafeSearch parameters — and by the guardian as a record of intent.
 *
 * What this class will NOT do: read browser history, inspect other apps' URLs, or claim to
 * block a domain system-wide. Claiming that would be the kind of lie this project exists to
 * avoid.
 *
 * Matching rules are deliberately strict and simple so they can be audited:
 *   * the host is lower-cased and its trailing dot removed;
 *   * `www.` is stripped from both sides;
 *   * an entry blocks the domain and every subdomain (`example.com` blocks `a.example.com`);
 *   * look-alikes (`notexample.com`, `example.com.evil.net`) never match.
 */
class WebShield(
    /** The user's own extra domains. */
    domains: List<String>,
) {

    /** Convenience constructor for production code. */
    constructor(rules: RulesStore) : this(rules.domains())

    private val blocked: Set<String> = domains.map { normalise(it) }.filter { it.isNotBlank() }.toSet()

    val isEmpty: Boolean get() = blocked.isEmpty()

    fun isBlocked(rawUrlOrHost: String): Boolean {
        val host = hostOf(rawUrlOrHost) ?: return false
        return isBlockedHost(host)
    }

    fun isBlockedHost(host: String): Boolean {
        val h = normalise(host)
        if (h.isBlank()) return false
        return blocked.any { entry -> h == entry || h.endsWith(".$entry") }
    }

    companion object {

        /** Extracts a lower-cased host from a URL or returns the input when it is already a host. */
        fun hostOf(raw: String): String? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null
            val withScheme = if (trimmed.contains("://")) trimmed else "https://$trimmed"
            return runCatching {
                val uri = java.net.URI(withScheme)
                uri.host?.lowercase()?.trimEnd('.')
            }.getOrNull()?.takeIf { it.isNotBlank() }
        }

        fun normalise(hostOrDomain: String): String =
            hostOrDomain.trim().lowercase().trimEnd('.').removePrefix("www.")

        /**
         * Search engines whose SafeSearch can be forced with a URL parameter. The resolver
         * already enforces this network-wide; the parameter is belt-and-braces for the in-app
         * browser and for anyone whose resolver is temporarily unreachable.
         */
        fun withSafeSearch(url: String): String {
            val host = hostOf(url) ?: return url
            return when {
                host.endsWith("google.com") && !url.contains("safe=active") ->
                    appendQuery(url, "safe=active")
                host.endsWith("bing.com") && !url.contains("adlt=strict") ->
                    appendQuery(url, "adlt=strict")
                host.endsWith("duckduckgo.com") && !url.contains("kp=1") ->
                    appendQuery(url, "kp=1")
                host == "youtube.com" || host.endsWith(".youtube.com") ->
                    // The resolver maps YouTube to restrict.youtube.com; for the in-app view we
                    // at least pin the parameter the desktop site honours.
                    if (url.contains("/watch") || url.contains("/shorts")) appendQuery(url, "bpctr=9999999999")
                    else url
                else -> url
            }
        }

        private fun appendQuery(url: String, pair: String): String {
            val separator = if (url.contains('?')) '&' else '?'
            return url + separator + pair
        }
    }
}
