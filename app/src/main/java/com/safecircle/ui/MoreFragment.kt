package com.safecircle.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.safecircle.BuildConfig
import com.safecircle.R
import com.safecircle.circle.CircleManager
import com.safecircle.coach.CoachScheduler
import com.safecircle.core.AppLanguage
import com.safecircle.core.Intervention
import com.safecircle.core.SettingsKeys
import com.safecircle.data.CircleRepository
import com.safecircle.circle.Pairing

/**
 * More — language, coach toggles, plan/values, circle export/import, privacy statement,
 * erase-my-data, and About.
 *
 * Import is the one place a QR can touch the lock: if the imported payload carries the
 * PIN *fingerprint* (never the PIN), the replacement phone keeps the same buddy lock.
 * The copy says so before the scan starts.
 */
class MoreFragment : Fragment(R.layout.fragment_more) {

    private lateinit var repo: CircleRepository
    private lateinit var manager: CircleManager

    private val scanLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@registerForActivityResult
        val raw = result.data?.getStringExtra(ScannerActivity.EXTRA_RESULT) ?: return@registerForActivityResult
        val payload = Pairing.decodeSettings(raw)
        if (payload == null) {
            Toast.makeText(requireContext(), R.string.qr_invalid, Toast.LENGTH_LONG).show()
            return@registerForActivityResult
        }
        val summary = manager.importSettings(payload)
        Toast.makeText(
            requireContext(),
            getString(R.string.more_import_done, summary.domainsImported, payload.circleName),
            Toast.LENGTH_LONG,
        ).show()
        reload()
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        inflater.inflate(R.layout.fragment_more, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        repo = CircleRepository(requireContext())
        manager = CircleManager(requireContext())

        // Language row
        bindRow(view.findViewById(R.id.rowLanguage), R.drawable.ic_language, getString(R.string.more_language), currentLangLabel(), true) {
            pickLanguage()
        }

        // Coach row
        val rowCoach = view.findViewById<View>(R.id.rowCoach)
        bindRow(rowCoach, R.drawable.ic_coach, getString(R.string.more_coach_title), getString(R.string.more_coach_desc), false, null)
        val coachSwitch = rowCoach.findViewById<MaterialSwitch>(R.id.switchRow)
        coachSwitch.visibility = View.VISIBLE
        coachSwitch.isChecked = repo.settings.getBoolean(SettingsKeys.COACH_NUDGES, true)
        coachSwitch.setOnCheckedChangeListener { _, checked ->
            repo.settings.putBoolean(SettingsKeys.COACH_NUDGES, checked)
            if (checked) CoachScheduler.scheduleFromPattern(requireContext()) else CoachScheduler.cancel(requireContext())
        }

        // Smart nudges row
        val rowNudges = view.findViewById<View>(R.id.rowNudges)
        bindRow(rowNudges, R.drawable.ic_clock, getString(R.string.more_smart_nudges), getString(R.string.more_smart_nudges_desc), false, null)
        val nudgeSwitch = rowNudges.findViewById<MaterialSwitch>(R.id.switchRow)
        nudgeSwitch.visibility = View.VISIBLE
        nudgeSwitch.isChecked = repo.settings.getBoolean(SettingsKeys.SMART_NUDGES, true)
        nudgeSwitch.setOnCheckedChangeListener { _, checked ->
            repo.settings.putBoolean(SettingsKeys.SMART_NUDGES, checked)
        }

        // Plan / values
        view.findViewById<android.widget.Button>(R.id.btnEditPlan).setOnClickListener {
            PlanDialog.show(requireContext()) { reload() }
        }
        view.findViewById<android.widget.Button>(R.id.btnSaveValues).setOnClickListener {
            val text = view.findViewById<EditText>(R.id.etValues).text?.toString().orEmpty()
            repo.plan.save(repo.plan.get().copy(values = text.trim()))
            Toast.makeText(requireContext(), R.string.saved, Toast.LENGTH_SHORT).show()
        }

        // Export / import
        bindRow(view.findViewById(R.id.rowExport), R.drawable.ic_export, getString(R.string.more_export), getString(R.string.more_export_desc), true) {
            askExportOptions()
        }
        bindRow(view.findViewById(R.id.rowImport), R.drawable.ic_import, getString(R.string.more_import), getString(R.string.more_import_desc), true) {
            scanLauncher.launch(Intent(requireContext(), ScannerActivity::class.java))
        }

        // Erase
        bindRow(view.findViewById(R.id.rowErase), R.drawable.ic_close, getString(R.string.more_erase_title), getString(R.string.more_erase_desc), true) {
            confirmErase()
        }

        // About
        view.findViewById<TextView>(R.id.tvVersion).text = getString(R.string.more_version, BuildConfig.VERSION_NAME)
        view.findViewById<TextView>(R.id.tvSource).setOnClickListener {
            // No network permission: open the repository in the user's browser instead of in-app.
            runCatching {
                startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://github.com/developeraman146-crypto/safecircle")))
            }
        }

        reload()
    }

    fun reload() {
        if (!isAdded) return
        val v = view ?: return
        val plan = repo.plan.get()
        val action = Intervention.byKey(plan.whenThen)
        val language = AppLanguage.fromCode(repo.settings.get(SettingsKeys.LANGUAGE))
        v.findViewById<TextView>(R.id.tvPlanValue).text =
            if (language == AppLanguage.BENGALI) action.titleBn else action.titleEn
        val et = v.findViewById<EditText>(R.id.etValues)
        if (et.text.isNullOrBlank()) et.setText(plan.values)
        v.findViewById<TextView>(R.id.rowLanguage, R.id.tvSubtitle).text =
            if (language == AppLanguage.BENGALI) "বাংলা" else "English"
    }

    /** Finds a child view inside an <include>-inflated row. */
    private fun <T : android.view.View> android.view.View.findViewById(rowId: Int, childId: Int): T =
        findViewById<T>(rowId).findViewById<T>(childId)

    private fun currentLangLabel(): String {
        val lang = AppLanguage.fromCode(repo.settings.get(SettingsKeys.LANGUAGE))
        return if (lang == AppLanguage.BENGALI) "বাংলা (Bengali)" else "English"
    }

    private fun pickLanguage() {
        val langs = AppLanguage.entries
        val labels = langs.map { it.label(requireContext()) }.toTypedArray()
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.more_language)
            .setItems(labels) { _, which ->
                repo.settings.put(SettingsKeys.LANGUAGE, langs[which].code)
                // Recreate the activity so the whole tree picks up the new configuration.
                requireActivity().recreate()
            }
            .show()
    }

    private fun askExportOptions() {
        val includePin = booleanArrayOf(false)
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.more_export)
            .setMessage(R.string.more_export_pin_warning)
            .setMultiChoiceItems(
                arrayOf(getString(R.string.more_export_include_pin)),
                includePin,
            ) { _, which, checked -> includePin[0] = checked }
            .setPositiveButton(R.string.more_export) { _, _ ->
                val payload = manager.exportSettings(includePin[0])
                QrDialogs.show(requireContext(), Pairing.encodeSettings(payload), getString(R.string.more_export))
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun confirmErase() {
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.more_erase_confirm)
            .setMessage(R.string.more_erase_desc)
            .setPositiveButton(R.string.delete) { _, _ ->
                repo.urges.deleteAll()
                repo.plan.save(com.safecircle.core.Plan())
                Toast.makeText(requireContext(), R.string.more_erase_done, Toast.LENGTH_LONG).show()
                reload()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    /**
     * Wires a settings row: icon, title, subtitle, optional chevron and click.
     * Rows are reused for switches too; callers show the switch themselves.
     */
    private fun bindRow(
        row: View,
        icon: Int,
        title: String,
        subtitle: String?,
        chevron: Boolean,
        onClick: (() -> Unit)?,
    ) {
        row.findViewById<android.widget.ImageView>(R.id.ivIcon).setImageResource(icon)
        row.findViewById<TextView>(R.id.tvTitle).text = title
        val sub = row.findViewById<TextView>(R.id.tvSubtitle)
        sub.text = subtitle.orEmpty()
        sub.visibility = if (subtitle.isNullOrBlank()) View.GONE else View.VISIBLE
        row.findViewById<View>(R.id.ivChevron).visibility = if (chevron) View.VISIBLE else View.GONE
        row.isClickable = onClick != null
        row.setOnClickListener { onClick?.invoke() }
    }
}
