package com.safecircle.ui

import android.app.TimePickerDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import com.google.android.material.materialswitch.MaterialSwitch
import com.safecircle.R
import com.safecircle.core.Dates
import com.safecircle.core.GateResult
import com.safecircle.core.SettingsKeys
import com.safecircle.data.BlockedApp
import com.safecircle.data.CircleRepository
import com.safecircle.security.BypassGuard
import com.safecircle.security.DnsEnforcer
import com.safecircle.security.DnsPolicy
import com.safecircle.security.FamilyResolver
import com.safecircle.security.GuardianService
import com.safecircle.security.PinGate
import com.safecircle.security.PinGateProvider
import com.safecircle.security.ShieldAccessibilityService

/**
 * Protection tab.
 *
 * The rule this screen follows: it is always honest about the current state, and every
 * destructive control is behind the buddy gate. Turning something ON is free; turning it
 * OFF needs the buddy.
 */
class ProtectFragment : Fragment(R.layout.fragment_protect) {

    private lateinit var repo: CircleRepository
    private lateinit var dns: DnsEnforcer
    private lateinit var gate: PinGate
    private lateinit var bypass: BypassGuard

    private val lockLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val action = pendingLockedAction
        val pending = pendingLockedBlock
        pendingLockedAction = null
        pendingLockedBlock = null
        // Belt and braces: RESULT_OK is a UI signal, never an authorisation. The gate must
        // still hold an unlock bound to *this* action, and the action itself consumes it.
        if (result.resultCode == android.app.Activity.RESULT_OK && action != null && pending != null) {
            if (gate.isUnlockedFor(action)) {
                gate.withBuddyUnlock(action) { pending() }
            }
        }
        reload()
    }
    private var pendingLockedAction: String? = null
    private var pendingLockedBlock: (() -> Unit)? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        inflater.inflate(R.layout.fragment_protect, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        repo = CircleRepository(requireContext())
        gate = PinGateProvider.get(requireContext())
        dns = DnsEnforcer(requireContext(), gate)
        bypass = BypassGuard(requireContext())

        view.findViewById<Button>(R.id.btnDnsApply).setOnClickListener { applyDns() }
        view.findViewById<Button>(R.id.btnDnsManual).setOnClickListener {
            runCatching { startActivity(dns.manualSettingsIntent()) }
        }
        view.findViewById<Button>(R.id.btnDnsChange).setOnClickListener { chooseResolver() }
        view.findViewById<Button>(R.id.btnDnsCopy).setOnClickListener { copyResolverHostname() }
        view.findViewById<Button>(R.id.btnAddApp).setOnClickListener { addBlockedApp() }
        view.findViewById<Button>(R.id.btnAddDomain).setOnClickListener { addDomain() }
        view.findViewById<Button>(R.id.btnRouterGuide).setOnClickListener {
            startActivity(Intent(requireContext(), RouterGuideActivity::class.java))
        }

        view.findViewById<MaterialSwitch>(R.id.switchReels).setOnCheckedChangeListener { _, checked ->
            val current = ShieldAccessibilityService.isEnabled(requireContext())
            if (checked == current) return@setOnCheckedChangeListener
            if (!checked) {
                withBuddyUnlock("rule.disable.reels") { ShieldAccessibilityService.setEnabled(requireContext(), false) }
            } else {
                // Turning protection ON never needs a PIN: only making the phone less safe does.
                ShieldAccessibilityService.setEnabled(requireContext(), true)
                openAccessibilitySettingsWithDisclosure()
            }
            reload()
        }

        view.findViewById<Button>(R.id.btnGuardian).setOnClickListener {
            val running = repo.settings.getBoolean(SettingsKeys.GUARDIAN_RUNNING, false)
            if (running) {
                withBuddyUnlock("guardian.stop") {
                    repo.settings.putBoolean(SettingsKeys.GUARDIAN_RUNNING, false)
                    GuardianService.stop(requireContext())
                }
            } else {
                repo.settings.putBoolean(SettingsKeys.GUARDIAN_RUNNING, true)
                GuardianService.start(requireContext())
            }
            reload()
        }

        reload()
    }

    fun reload() {
        if (!isAdded) return
        val v = view ?: return
        val resolver = FamilyResolver.fromId(repo.settings.get(SettingsKeys.RESOLVER))
        val state = dns.read()

        v.findViewById<TextView>(R.id.tvDnsState).text = getString(R.string.protect_dns_current, state.describe())
        val manualHint = v.findViewById<TextView>(R.id.tvDnsManualHint)
        val manualBtn = v.findViewById<Button>(R.id.btnDnsManual)
        val applyBtn = v.findViewById<Button>(R.id.btnDnsApply)
        when (DnsPolicy.guidance(state, resolver)) {
            DnsPolicy.Guidance.OK -> {
                applyBtn.visibility = View.GONE
                manualBtn.visibility = View.GONE
                manualHint.visibility = View.GONE
            }
            DnsPolicy.Guidance.ONE_TAP_FIX -> {
                applyBtn.visibility = View.VISIBLE
                manualBtn.visibility = View.GONE
                manualHint.visibility = View.GONE
            }
            DnsPolicy.Guidance.BUDDY_PIN_TO_FIX -> {
                applyBtn.visibility = View.VISIBLE
                manualBtn.visibility = View.VISIBLE
                manualHint.visibility = View.VISIBLE
            }
        }

        // Apps
        val appsList = v.findViewById<LinearLayout>(R.id.listApps)
        val apps = repo.rules.apps()
        appsList.removeAllViews()
        apps.forEach { app -> appsList.addView(blockedRow(app.label, windowText(app)) { confirmRemoveApp(app) }) }
        v.findViewById<View>(R.id.tvAppsNone).visibility = if (apps.isEmpty()) View.VISIBLE else View.GONE

        // Domains
        val domainsList = v.findViewById<LinearLayout>(R.id.listDomains)
        val domains = repo.rules.domains()
        domainsList.removeAllViews()
        domains.forEach { d -> domainsList.addView(blockedRow(d, null) { confirmRemoveDomain(d) }) }
        v.findViewById<View>(R.id.tvDomainsNone).visibility = if (domains.isEmpty()) View.VISIBLE else View.GONE

        // Reels switch
        val reelsSwitch = v.findViewById<MaterialSwitch>(R.id.switchReels)
        reelsSwitch.isChecked = ShieldAccessibilityService.isEnabled(requireContext())

        // Bypass
        val bypass = bypass.status()
        val tvBypass = v.findViewById<TextView>(R.id.tvBypass)
        tvBypass.text = when (bypass.level) {
            BypassGuard.BypassStatus.Level.OK -> getString(R.string.protect_bypass_ok)
            else -> buildString {
                if (bypass.vpnActive) append(getString(R.string.protect_bypass_vpn_active))
                if (bypass.installedApps.isNotEmpty()) {
                    if (isNotEmpty()) append("\n")
                    append(getString(
                        R.string.protect_bypass_apps,
                        bypass.installedApps.size,
                        bypass.installedApps.joinToString { it.label }.take(160),
                    ))
                }
            }
        }

        // Guardian
        val running = repo.settings.getBoolean(SettingsKeys.GUARDIAN_RUNNING, false)
        v.findViewById<TextView>(R.id.tvGuardian).text =
            getString(if (running) R.string.protect_guardian_on else R.string.protect_guardian_off)
        v.findViewById<Button>(R.id.btnGuardian).text =
            getString(if (running) R.string.protect_guardian_stop else R.string.protect_guardian_start)
    }

    /**
     * One-tap repair of the DNS setting. This only ever turns protection *on* or points it at
     * the same family resolver, so it is never lock-sensitive and never asks for a PIN.
     */
    private fun applyDns() {
        val resolver = FamilyResolver.fromId(repo.settings.get(SettingsKeys.RESOLVER))
        when (dns.applyProtection(resolver)) {
            DnsEnforcer.ApplyResult.Applied, DnsEnforcer.ApplyResult.AlreadyApplied -> showSaved()
            DnsEnforcer.ApplyResult.ManualRequired -> openDnsManualGuide()
            DnsEnforcer.ApplyResult.BuddyPinRequired -> Unit // unreachable: applyProtection never gates
            DnsEnforcer.ApplyResult.Rejected -> toast(getString(R.string.error_generic))
        }
        reload()
    }

    /**
     * Choosing a *different* resolver is lock-sensitive once protection is active: it is how
     * someone would quietly move the phone onto an unfiltered resolver while telling the buddy
     * the lock is on. So the choice is stored, then applied through [DnsEnforcer.changeProtection],
     * which asks for the buddy PIN.
     */
    private fun chooseResolver() {
        val options = FamilyResolver.entries.map { it.labelEn }.toTypedArray()
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.protect_dns_choose)
            .setItems(options) { _, which ->
                val chosen = FamilyResolver.entries[which]
                repo.settings.put(SettingsKeys.RESOLVER, chosen.id)
                when (dns.changeProtection(chosen)) {
                    DnsEnforcer.ApplyResult.Applied, DnsEnforcer.ApplyResult.AlreadyApplied -> showSaved()
                    DnsEnforcer.ApplyResult.ManualRequired -> openDnsManualGuide()
                    DnsEnforcer.ApplyResult.BuddyPinRequired ->
                        withBuddyUnlock("dns.change") { applyChosenResolver() }
                    DnsEnforcer.ApplyResult.Rejected -> toast(getString(R.string.error_generic))
                }
                reload()
            }
            .show()
    }

    /**
     * Copies the active family resolver's hostname so it can be pasted into Android's
     * Private DNS settings. Copying is never lock-sensitive: the hostname is public
     * (family.cloudflare-dns.com) and copying alone changes nothing on the phone.
     */
    private fun copyResolverHostname() {
        val resolver = FamilyResolver.fromId(repo.settings.get(SettingsKeys.RESOLVER))
        val clipboard = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("resolver", resolver.hostname))
        toast(getString(R.string.copied))
    }

    /** Runs *after* a successful unlock; the write itself is no longer gated, so it cannot re-prompt. */
    private fun applyChosenResolver() {
        val chosen = FamilyResolver.fromId(repo.settings.get(SettingsKeys.RESOLVER))
        when (dns.applyProtection(chosen)) {
            DnsEnforcer.ApplyResult.Applied, DnsEnforcer.ApplyResult.AlreadyApplied -> showSaved()
            DnsEnforcer.ApplyResult.ManualRequired -> openDnsManualGuide()
            else -> Unit
        }
        reload()
    }

    private fun showSaved() = toast(getString(R.string.saved))

    private fun openDnsManualGuide() {
        toast(getString(R.string.protect_dns_manual))
        runCatching { startActivity(dns.manualSettingsIntent()) }
    }

    private fun addDomain() {
        val v = view ?: return
        val input = v.findViewById<EditText>(R.id.etDomain)
        val raw = input.text?.toString()?.trim().orEmpty()
        if (raw.isBlank()) return
        repo.rules.addDomain(raw, System.currentTimeMillis())
        input.setText("")
        reload()
    }

    private fun confirmRemoveDomain(domain: String) {
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.delete)
            .setMessage(domain)
            .setPositiveButton(R.string.delete) { _, _ ->
                // Removing a block makes the phone less safe → locked action.
                withBuddyUnlock("rule.disable.blocker") { repo.rules.removeDomain(domain); reload() }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun confirmRemoveApp(app: BlockedApp) {
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.delete)
            .setMessage(app.label)
            .setPositiveButton(R.string.delete) { _, _ ->
                withBuddyUnlock("rule.disable.blocker") { repo.rules.removeApp(app.packageName); reload() }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    /** Opens the app picker, then the hours picker. Both are local queries. */
    private fun addBlockedApp() {
        val pm = requireContext().packageManager
        // getInstalledApplications returns every package on the device, including system
        // internals with no launcher icon (Android System, overlay packages, the
        // navigation bar). Only apps the user can actually open can be meaningfully
        // blocked — and updated system apps like YouTube stay visible, because they
        // do have a launcher.
        val installed = pm.getInstalledApplications(0)
            .filter { it.packageName != requireContext().packageName }
            .filter { pm.getLaunchIntentForPackage(it.packageName) != null }
            .map { pm.getApplicationLabel(it).toString() to it.packageName }
            .sortedBy { it.first.lowercase() }
        val labels = installed.map { it.first }.toTypedArray()

        AlertDialog.Builder(requireContext())
            .setTitle(R.string.protect_apps_add)
            .setItems(labels) { _, which ->
                val (label, pkg) = installed[which]
                askWindow(label) { start, end ->
                    repo.rules.addApp(pkg, label, start, end)
                    reload()
                }
            }
            .show()
    }

    private fun askWindow(label: String, onPicked: (Int, Int) -> Unit) {
        val options = arrayOf(
            getString(R.string.protect_apps_always),
            "23:00 – 06:00",
            "22:00 – 07:00",
            "00:00 – 06:00",
            "20:00 – 06:00",
            getString(R.string.protect_apps_custom),
        )
        AlertDialog.Builder(requireContext())
            .setTitle(label)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> onPicked(0, 1439)
                    1 -> onPicked(23 * 60, 6 * 60)
                    2 -> onPicked(22 * 60, 7 * 60)
                    3 -> onPicked(0, 6 * 60)
                    4 -> onPicked(20 * 60, 6 * 60)
                    else -> askCustomWindow(label, onPicked)
                }
            }
            .show()
    }

    /**
     * Custom block window: two 24-hour time pickers, start first then end.
     * Cancelling either picker picks nothing. Windows may wrap midnight, like the presets.
     */
    private fun askCustomWindow(label: String, onPicked: (Int, Int) -> Unit) {
        TimePickerDialog(requireContext(), { _, startHour, startMinute ->
            TimePickerDialog(requireContext(), { _, endHour, endMinute ->
                onPicked(startHour * 60 + startMinute, endHour * 60 + endMinute)
            }, 6, 0, true).apply { setTitle(label); show() }
        }, 23, 0, true).apply { setTitle(label); show() }
    }

    private fun windowText(app: BlockedApp): String =
        if (app.startMinute == 0 && app.endMinute >= 1439) getString(R.string.protect_apps_always)
        else getString(R.string.protect_apps_window, Dates.formatHhMm(app.startMinute), Dates.formatHhMm(app.endMinute))

    private fun blockedRow(name: String, detail: String?, onRemove: () -> Unit): View {
        val row = layoutInflater.inflate(R.layout.item_blocked_row, null, false)
        row.findViewById<TextView>(R.id.tvName).text = name
        row.findViewById<TextView>(R.id.tvDetail).text = detail.orEmpty()
        row.findViewById<View>(R.id.btnRemove).setOnClickListener { onRemove() }
        return row
    }

    /**
     * Every lock-sensitive control funnels through here. It launches [LockActivity] and
     * only runs [action] after a RESULT_OK *and* a fresh gate check by the caller action.
     */
    private fun withBuddyUnlock(action: String, block: () -> Unit) {
        if (!gate.isPinSet()) {
            toast(getString(R.string.lock_no_pin))
            return
        }
        // An unlock is per-action and single use. Reuse within the TTL is not allowed.
        if (gate.withBuddyUnlock(action) { block() } != null) return

        pendingLockedAction = action
        pendingLockedBlock = block
        val i = Intent(requireContext(), LockActivity::class.java).putExtra(LockActivity.EXTRA_ACTION, action)
        lockLauncher.launch(i)
    }

    private fun openAccessibilitySettingsWithDisclosure() {
        startActivity(Intent(requireContext(), ShieldConsentActivity::class.java))
    }

    private fun toast(msg: String) {
        Toast.makeText(requireContext(), msg, Toast.LENGTH_LONG).show()
    }
}
