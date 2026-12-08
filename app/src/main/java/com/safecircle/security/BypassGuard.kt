package com.safecircle.security

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build

/**
 * BypassGuard — detects the ways protection can be routed around, and none of them are
 * network calls: everything here runs locally against the package manager and the
 * connectivity APIs.
 *
 * Three classes of bypass:
 *
 *  1. VPN apps — a VPN can carry DNS itself, so Private DNS never sees the lookup.
 *  2. Tor / proxy tools — same problem through a local proxy.
 *  3. The OS's own VPN while protection is on — reported separately because a "VPN on"
 *     state is often legitimate (a corporate Wi-Fi profile), so the app only *warns*.
 *
 * The app cannot forbid installation of these apps without device-owner mode (which would
 * mean the user hands their phone to an admin — explicitly out of scope). What it can do,
 * and does, is make the bypass impossible to hide: the guardian raises a persistent,
 * buddy-visible state and the DNS tab explains exactly what happened.
 */
class BypassGuard(private val context: Context) {

    companion object {
        /**
         * Known VPN / Tor / proxy / anti-filter packages. Kept in code (not a downloaded
         * list) so the app needs no network and the list is auditable in one place.
         * Matched both by exact package name and by keyword in the package name.
         */
        val KNOWN_BYPASS_PACKAGES: Set<String> = setOf(
            // VPN clients
            "com.psiphon3", "com.psiphon3.subscription",
            "com.tunnelbear.android", "com.nordvpn.android", "com.expressvpn.vpn",
            "com.surfshark.vpnclient.android", "com.protonvpn.android",
            "com.windscribe.vpn", "com.hotspotshield.android.vpn",
            "com.free.vpn.super.hotspot.proxy", "org.torproject.android",
            "org.torproject.torbrowser", "com.torproject.torbrowser",
            // Local proxy / DNS override tools
            "com.cloudflare.onedotonedotonedotone",
            "org.pihole.control",
            "com.privateinternetaccess.android",
            "com.warp.plus", "com.cloudflare.warp",
        )

        /** Keyword heuristics for packages we have not seen before. */
        val BYPASS_KEYWORDS = listOf("vpn", "tor", "proxy", "psiphon", "warp", "shadowsocks", "v2ray", "clash")

        /** Apps that are themselves a way around a domain blocklist; flagged for the user. */
        val BYPASS_CATEGORIES = setOf("proxy", "vpn")
    }

    data class BypassApp(val packageName: String, val label: String, val reason: String)

    /** VPN/Tor/proxy packages currently installed on the device. Empty list = good. */
    fun installedBypassApps(): List<BypassApp> {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 33) {
            PackageManager.ApplicationInfoFlags.of(PackageManager.GET_META_DATA.toLong())
        } else {
            null
        }
        val apps: List<ApplicationInfo> = runCatching {
            if (Build.VERSION.SDK_INT >= 33) {
                pm.getInstalledApplications(flags!!)
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledApplications(PackageManager.GET_META_DATA)
            }
        }.getOrDefault(emptyList())

        return apps.mapNotNull { info ->
            val pkg = info.packageName.lowercase()
            val hit = KNOWN_BYPASS_PACKAGES.any { it.equals(pkg, true) } ||
                BYPASS_KEYWORDS.any { pkg.contains(it) }
            if (!hit) return@mapNotNull null
            BypassApp(
                packageName = info.packageName,
                label = runCatching { pm.getApplicationLabel(info).toString() }.getOrDefault(info.packageName),
                reason = when {
                    pkg.contains("tor") -> "Tor"
                    pkg.contains("proxy") -> "Proxy"
                    else -> "VPN"
                },
            )
        }.sortedBy { it.label }
    }

    /**
     * True when the *system* currently reports an active VPN network. On Android 8+
     * this is available without onboarding the user through a VPN consent dialog.
     */
    fun isSystemVpnActive(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps: NetworkCapabilities = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
    }

    /**
     * The status the guardian and the UI both use.
     * [level] is intentionally conservative: an active VPN is only a warning, because
     * some Wi-Fi networks (school, office) route through one legitimately.
     */
    fun status(): BypassStatus {
        val apps = installedBypassApps()
        val vpn = isSystemVpnActive()
        return BypassStatus(
            installedApps = apps,
            vpnActive = vpn,
            level = when {
                apps.isNotEmpty() && vpn -> BypassStatus.Level.DANGER
                vpn -> BypassStatus.Level.WARNING
                apps.isNotEmpty() -> BypassStatus.Level.WARNING
                else -> BypassStatus.Level.OK
            },
        )
    }

    data class BypassStatus(val installedApps: List<BypassApp>, val vpnActive: Boolean, val level: Level) {
        enum class Level { OK, WARNING, DANGER }
    }

    /** Opens the system screen where an app's network access can be limited by hand. */
    fun openAppNetworkRestrictions(): Intent = Intent(android.provider.Settings.ACTION_VPN_SETTINGS)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

}
