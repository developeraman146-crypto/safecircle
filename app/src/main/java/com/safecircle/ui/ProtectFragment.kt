package com.safecircle.ui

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
import androidx.core.app.NotificationManagerCompat
import androidx.fragment.app.Fragment
import com.google.android.material.materialswitch.MaterialSwitch
import com.safecircle.R
import com.safecircle.core.Dates
import com.safecircle.core.GateResult
import com.safecircle.core.SettingsKeys
import com.safecircle.core.SystemClock
import com.safecircle.data.BlockedApp
import com.safecircle.data.CircleRepository
import com.safecircle.security.BuddyPinStore
import com.safecircle.security.BypassGuard
import com.safecircle.security.DnsEnforcer
import com.safecircle.security.DnsPolicy
import com.safecircle.security.FamilyResolver
import com.safecircle.security.GuardianService
import com.safecircle.security.PinGate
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
        if (result.resultCode == android.app.Activity.RESULT_OK) pendingLockedAction?.invoke()
        pendingLockedAction = null
        reload()
    }
    private var pendingLockedAction: (() -> Unit)? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        inflater.inflate(R.layout.fragment_protect, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        repo = CircleRepository(requireContext())
        gate = PinGate(BuddyPinStore(requireContext()), SystemClock).also { it.restoreRateLimit() }
        dns = DnsEnforcer(requireContext(), gate)
        bypass = BypassGuard(requireContext())

        view.findViewById<Button>(R.id.btnDnsApply).setOnClickListener { applyDns() }
        view.findViewById<Button>(R.id.btnDnsManual).setOnClickListener {
            runCatching { startActivity(dns.manualSettingsIntent()) }
        }
        view.findViewById<Button>(R.id.btnDnsChange).setOnClickListener { chooseResolver() }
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

    private fun applyDns() {
        val resolver = FamilyResolver.fromId(repo.settings.get(SettingsKeys.RESOLVER))
        when (dns.applyProtection(resolver)) {
            DnsEnforcer.ApplyResult.Applied, DnsEnforcer.ApplyResult.AlreadyApplied -> {
                Toast.makeText(requireContext(), R.string.saved, Toast.LENGTH_SHORT).show()
            }
            DnsEnforcer.ApplyResult.ManualRequired -> {
                Toast.makeText(requireContext(), R.string.protect_dns_manual, Toast.LENGTH_LONG).show()
                runCatching { startActivity(dns.manualSettingsIntent()) }
            }
            DnsEnforcer.ApplyResult.BuddyPinRequired -> withBuddyUnlock("dns.change") { applyDns() }
            DnsEnforcer.ApplyResult.Rejected -> Toast.makeText(requireContext(), R.string.error_generic, Toast.LENGTH_SHORT).show()
        }
        reload()
    }

    private fun chooseResolver() {
        val options = FamilyResolver.entries.map { it.labelEn }.toTypedArray()
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.protect_dns_choose)
            .setItems(options) { _, which ->
                val chosen = FamilyResolver.entries[which]
                repo.settings.put(SettingsKeys.RESOLVER, chosen.id)
                when (dns.applyProtection(chosen)) {
                    DnsEnforcer.ApplyResult.ManualRequired ->
                        runCatching { startActivity(dns.manualSettingsIntent()) }
                    else -> Unit
                }
                reload()
            }
            .show()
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
        val installed = pm.getInstalledApplications(0)
            .filter { it.packageName != requireContext().packageName }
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
        )
        AlertDialog.Builder(requireContext())
            .setTitle(label)
            .setItems(options) { _, which ->
                val window = when (which) {
                    0 -> 0 to 1439
                    1 -> 23 * 60 to 6 * 60
                    2 -> 22 * 60 to 7 * 60
                    3 -> 0 to 6 * 60
                    else -> 20 * 60 to 6 * 60
                }
                onPicked(window.first, window.second)
            }
            .show()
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
        if (gate.isUnlocked()) {
            block()
            return
        }
        pendingLockedAction = block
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
