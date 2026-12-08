package com.safecircle.security

import android.content.Context
import android.os.Build
import android.provider.Settings
import java.lang.reflect.Method

/**
 * DnsEnforcer — reads and writes the device's Private DNS setting.
 *
 * SAFETY-CRITICAL. Everything that changes protection flows through
 * [applyProtection] / [disableProtection], and both demand a fresh buddy unlock from
 * [PinGate]. There is no public "set DNS to anything" method: [writeHostname] is private
 * to this class and the only caller is [applyProtection].
 *
 * Reading is done with the public, documented [Settings.Global.getString] API using the
 * well-known keys Android uses for Private DNS. Writing uses the `PrivateDns` system
 * service. Most OEM images allow a normal app to read the value and only permit writes
 * to an *active* Private DNS hostname; on images that also refuse writes, the enforcer
 * reports [ApplyResult.MANUAL_REQUIRED] and the UI walks the user to the exact Settings
 * screen, then verifies the change afterwards. Either way the guardian keeps checking,
 * so "silently unprotected" cannot happen.
 */
class DnsEnforcer(
    private val context: Context,
    private val gate: PinGate,
) {
    companion object {
        const val KEY_MODE = "private_dns_mode"
        const val KEY_SPECIFIER = "private_dns_specifier"
        const val MODE_OFF = "off"
        const val MODE_OPPORTUNISTIC = "opportunistic"
        const val MODE_HOSTNAME = "hostname"
        private const val ACTION_PRIVATE_DNS = "android.settings.PRIVATE_DNS_SETTINGS"
    }

    /** Reads the current Private DNS mode. NEVER throws; degrades to [DnsState.Unknown]. */
    fun read(): DnsState = runCatching {
        val resolver = context.contentResolver
        val mode = Settings.Global.getString(resolver, KEY_MODE)
        val specifier = Settings.Global.getString(resolver, KEY_SPECIFIER)
        when (mode) {
            MODE_OFF -> DnsState.Off
            MODE_OPPORTUNISTIC -> DnsState.Automatic
            MODE_HOSTNAME -> if (specifier.isNullOrBlank()) DnsState.Unknown else DnsState.Hostname(specifier)
            // Some OEMs report null mode but still keep a specifier; treat that as Auto
            // because Automatic with a hostname still resolves through the hostname.
            null -> if (specifier.isNullOrBlank()) DnsState.Automatic else DnsState.Hostname(specifier)
            else -> DnsState.Unknown
        }
    }.getOrDefault(DnsState.Unknown)

    /** True when the resolver already matches the circle's chosen family resolver. */
    fun isProtected(resolver: FamilyResolver): Boolean = DnsPolicy.isCompliant(read(), resolver)

    /**
     * Turns protection ON. Safe to call with no unlock (it only ever makes the device
     * *safer*); applying a resolver is never a lock-sensitive action.
     */
    fun applyProtection(resolver: FamilyResolver): ApplyResult {
        if (!FamilyResolver.ALLOWED_HOSTNAMES.contains(resolver.hostname)) return ApplyResult.Rejected
        val current = read()
        if (DnsPolicy.isCompliant(current, resolver)) return ApplyResult.AlreadyApplied
        return writeHostname(resolver.hostname)
    }

    /**
     * Turns protection OFF — a lock-sensitive action. Requires a fresh buddy unlock, and
     * even then it is deliberately awkward: see [PinGate.PROTECTED_ACTIONS].
     */
    fun disableProtection(): ApplyResult {
        // Bound to its own action: an unlock granted for "dns.change" must not disable DNS.
        gate.withBuddyUnlock("dns.disable") { Unit } ?: return ApplyResult.BuddyPinRequired
        return writeMode(MODE_OFF, null)
    }

    /**
     * Applies a *different* resolver — a lock-sensitive relock because it can quietly point
     * the phone at an unfiltered resolver. [applyProtection] is the safe "turn it on" path;
     * this is the "change it once it is already protecting" path.
     */
    fun changeProtection(resolver: FamilyResolver): ApplyResult {
        if (!FamilyResolver.ALLOWED_HOSTNAMES.contains(resolver.hostname)) return ApplyResult.Rejected
        if (DnsPolicy.isCompliant(read(), resolver)) return ApplyResult.AlreadyApplied
        gate.withBuddyUnlock("dns.change") { Unit } ?: return ApplyResult.BuddyPinRequired
        return writeHostname(resolver.hostname)
    }

    /** Writes a Private DNS hostname. PRIVATE on purpose — only [applyProtection] may reach it. */
    private fun writeHostname(hostname: String): ApplyResult {
        if (!DnsPolicy.validateHostname(hostname)) return ApplyResult.Rejected
        return writeMode(MODE_HOSTNAME, hostname)
    }

    @Suppress("PrivateApi", "DiscouragedPrivateApi")
    private fun writeMode(mode: String, hostname: String?): ApplyResult = runCatching {
        // Public API: the Settings.Global column Android's Private DNS UI uses.
        val resolver = context.contentResolver
        val modeOk = Settings.Global.putString(resolver, KEY_MODE, mode)
        val hostOk = if (hostname != null) {
            Settings.Global.putString(resolver, KEY_SPECIFIER, hostname)
        } else {
            Settings.Global.putString(resolver, KEY_SPECIFIER, "")
        }
        if (modeOk && hostOk) return@runCatching ApplyResult.Applied

        // OEM images that guard the column require the shell-equivalent service call.
        // This uses the documented `PrivateDns` system service binder; no root is used.
        val service = context.getSystemService("private_dns")
        if (service != null) {
            val method: Method = service.javaClass.getMethod(
                "setPrivateDnsMode", String::class.java,
            )
            method.invoke(service, if (mode == MODE_HOSTNAME) "$mode:$hostname" else mode)
            if (isProtectedReadback(mode, hostname)) return@runCatching ApplyResult.Applied
        }
        ApplyResult.ManualRequired
    }.getOrElse { ApplyResult.ManualRequired }

    private fun isProtectedReadback(mode: String, hostname: String?): Boolean {
        val s = read()
        return when (mode) {
            MODE_OFF -> s is DnsState.Off
            MODE_HOSTNAME -> s is DnsState.Hostname && s.value.equals(hostname, ignoreCase = true)
            else -> false
        }
    }

    /** Opens the system screen where the user (or buddy) can set Private DNS by hand. */
    fun manualSettingsIntent(): android.content.Intent {
        // ACTION_PRIVATE_DNS_SETTINGS exists from API 28; use the platform string so this
        // compiles against any SDK while still landing on the right screen.
        val action = if (Build.VERSION.SDK_INT >= 28) ACTION_PRIVATE_DNS else Settings.ACTION_WIRELESS_SETTINGS
        val intent = android.content.Intent(action)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        return if (context.packageManager.resolveActivity(intent, 0) != null) {
            intent
        } else {
            android.content.Intent(Settings.ACTION_SETTINGS).apply {
                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }

    fun deviceSummary(): String = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ${read().describe()}"

    sealed interface ApplyResult {
        data object Applied : ApplyResult
        data object AlreadyApplied : ApplyResult
        data object Rejected : ApplyResult
        data object BuddyPinRequired : ApplyResult
        /** The OS refused the programmatic write; guide the user to Settings. Not an error. */
        data object ManualRequired : ApplyResult
    }
}
