package com.safecircle.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import com.google.android.material.materialswitch.MaterialSwitch
import com.safecircle.R
import com.safecircle.circle.CircleManager
import com.safecircle.core.PairingPayload
import com.safecircle.core.SettingsKeys
import com.safecircle.data.CircleRepository
import com.safecircle.circle.Pairing

/**
 * Buddy tab.
 *
 * The visible surface of the privacy rule: members are listed with a name and a streak
 * number, and the sharing switch is right there in the open. If sharing is off, the
 * number is not even fetched into the row.
 */
class BuddyFragment : Fragment(R.layout.fragment_buddy) {

    private lateinit var repo: CircleRepository
    private lateinit var manager: CircleManager

    private val scanLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@registerForActivityResult
        val raw = result.data?.getStringExtra(ScannerActivity.EXTRA_RESULT) ?: return@registerForActivityResult
        val pairing = Pairing.decodePairing(raw)
        if (pairing == null) {
            Toast.makeText(requireContext(), R.string.qr_invalid, Toast.LENGTH_LONG).show()
            return@registerForActivityResult
        }
        acceptPairing(pairing)
    }

    /**
     * Streak handoff. There is no server, so a buddy's number arrives the only honest way it
     * can: they choose to show it, and this phone reads the one integer in that QR.
     */
    private val streakScanLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode != Activity.RESULT_OK) return@registerForActivityResult
            val raw = result.data?.getStringExtra(ScannerActivity.EXTRA_RESULT) ?: return@registerForActivityResult
            receiveStreak(raw)
        }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        inflater.inflate(R.layout.fragment_buddy, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        repo = CircleRepository(requireContext())
        manager = CircleManager(requireContext())

        view.findViewById<Button>(R.id.btnShowCode).setOnClickListener { showMyCode() }
        view.findViewById<Button>(R.id.btnScanCode).setOnClickListener {
            scanLauncher.launch(Intent(requireContext(), ScannerActivity::class.java))
        }
        view.findViewById<Button>(R.id.btnSendEncourage).setOnClickListener { sendEncouragement() }
        view.findViewById<Button>(R.id.btnShareStreak).setOnClickListener { shareMyStreak() }
        view.findViewById<Button>(R.id.btnReceiveStreak).setOnClickListener {
            streakScanLauncher.launch(Intent(requireContext(), ScannerActivity::class.java))
        }

        val share = view.findViewById<MaterialSwitch>(R.id.switchShare)
        share.isChecked = repo.settings.getBoolean(SettingsKeys.SHARE_STREAKS, false)
        share.setOnCheckedChangeListener { _, checked ->
            repo.settings.putBoolean(SettingsKeys.SHARE_STREAKS, checked)
            reload()
        }

        reload()
    }

    fun reload() {
        if (!isAdded) return
        val v = view ?: return
        val circle = manager.activeCircle()
        val circleId = circle?.id
        val list = v.findViewById<LinearLayout>(R.id.listBuddies)
        val empty = v.findViewById<View>(R.id.emptyBuddies)
        val share = v.findViewById<MaterialSwitch>(R.id.switchShare)
        val sharing = repo.settings.getBoolean(SettingsKeys.SHARE_STREAKS, false)

        v.findViewById<TextView>(R.id.tvShareState).text = getString(
            if (sharing) R.string.buddy_share_warning_on else R.string.buddy_share_warning_off,
        )

        val rows = if (circleId == null) emptyList() else manager.buddySnapshot(circleId)
        list.removeAllViews()
        empty.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
        for (row in rows) {
            val item = layoutInflater.inflate(R.layout.item_buddy_row, list, false)
            item.findViewById<TextView>(R.id.tvInitial).text = row.displayName.take(1).uppercase()
            item.findViewById<TextView>(R.id.tvName).text = row.displayName
            item.findViewById<TextView>(R.id.tvStreak).text =
                if (row.streak != null) getString(R.string.buddy_streak_label, row.streak)
                else getString(R.string.buddy_streak_none)
            list.addView(item)
        }

        // Inbox
        val inbox = v.findViewById<LinearLayout>(R.id.listInbox)
        val emptyInbox = v.findViewById<View>(R.id.tvInboxEmpty)
        val self = repo.circles.selfMemberId()
        val messages = if (self == null) emptyList() else repo.encouragement.inbox(self)
        inbox.removeAllViews()
        emptyInbox.visibility = if (messages.isEmpty()) View.VISIBLE else View.GONE
        for (m in messages) {
            val item = layoutInflater.inflate(R.layout.item_inbox_row, inbox, false)
            item.findViewById<TextView>(R.id.tvFrom).text = m.fromMember.take(8)
            item.findViewById<TextView>(R.id.tvText).text = m.text
            inbox.addView(item)
        }
        if (self != null) repo.encouragement.markAllSeen(self)
        share.isChecked = sharing
    }

    /**
     * Shows a QR with this phone's streak — and nothing else. Refuses when sharing is off,
     * because a code that contradicts the switch would make the switch meaningless.
     */
    private fun shareMyStreak() {
        val context = requireContext()
        if (!repo.settings.getBoolean(SettingsKeys.SHARE_STREAKS, false)) {
            Toast.makeText(context, R.string.streak_share_off, Toast.LENGTH_LONG).show()
            return
        }
        val circle = manager.activeCircle() ?: return
        val self = repo.circles.selfMemberId() ?: return
        val streak = repo.streaks.current(self)
        val day = java.time.LocalDate.now().toString()
        val payload = com.safecircle.circle.StreakShare.payload(circle.id, self, streak, day)
        val encoded = com.safecircle.circle.StreakShare.encode(payload)
        com.google.android.material.dialog.MaterialAlertDialogBuilder(context)
            .setTitle(R.string.streak_share_title)
            .setMessage(R.string.streak_share_explain)
            .setPositiveButton(R.string.streak_share_btn) { _, _ ->
                QrDialogs.show(context, encoded, context.getString(R.string.streak_share_title))
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    /** Applies a scanned streak share, validating circle, freshness and membership first. */
    private fun receiveStreak(raw: String) {
        val context = requireContext()
        val payload = com.safecircle.circle.StreakShare.decode(raw)
        if (payload == null) {
            val stale = raw.startsWith("${com.safecircle.circle.StreakShare.SCHEME}://streak/")
            Toast.makeText(
                context,
                if (stale) R.string.streak_received_stale else R.string.streak_received_not_a_streak,
                Toast.LENGTH_LONG,
            ).show()
            return
        }
        val circle = manager.activeCircle()
        if (circle == null || circle.id != payload.circleId) {
            Toast.makeText(context, R.string.streak_received_wrong_circle, Toast.LENGTH_LONG).show()
            return
        }
        val known = repo.circles.buddies(circle.id).any { it.memberId == payload.memberId }
        if (!known) {
            Toast.makeText(context, R.string.streak_received_unknown_buddy, Toast.LENGTH_LONG).show()
            return
        }
        repo.receivedStreaks.put(
            memberId = payload.memberId,
            circleId = payload.circleId,
            streak = payload.streak,
            sharedDay = payload.day,
            now = System.currentTimeMillis(),
        )
        Toast.makeText(context, context.getString(R.string.streak_received, payload.streak), Toast.LENGTH_LONG).show()
        reload()
    }

    private fun showMyCode() {
        val circle = manager.activeCircle() ?: run {
            Toast.makeText(requireContext(), R.string.error_generic, Toast.LENGTH_SHORT).show()
            return
        }
        val myName = repo.circles.selfName()
        val payload = com.safecircle.core.PairingPayload(
            circleId = circle.id,
            circleName = circle.name,
            memberId = repo.circles.selfMemberId() ?: "",
            displayName = myName,
            check = com.safecircle.data.PayloadCheck.of(circle.id, repo.circles.selfMemberId() ?: "", myName),
        )
        QrDialogs.show(requireContext(), Pairing.encodePairing(payload), getString(R.string.onb_pair_title))
    }

    private fun acceptPairing(payload: PairingPayload) {
        // Joining links names only; the buddy types the PIN themselves on THIS phone in the
        // next dialog, then the circle is locked.
        manager.joinCircle(payload)
        PromptDialogs.askBuddyPin(requireContext()) {
            guardianStart()
            reload()
        }
    }

    private fun guardianStart() {
        com.safecircle.security.GuardianService.start(requireContext())
        repo.settings.putBoolean(SettingsKeys.GUARDIAN_RUNNING, true)
    }

    private fun sendEncouragement() {
        val v = view ?: return
        val text = v.findViewById<EditText>(R.id.etEncourage).text?.toString()?.trim().orEmpty()
        if (text.isBlank()) return
        val circleId = manager.activeCircle()?.id ?: return
        val buddies = manager.buddySnapshot(circleId).filter { !it.isMe }
        if (buddies.isEmpty()) {
            Toast.makeText(requireContext(), R.string.buddy_empty_title, Toast.LENGTH_SHORT).show()
            return
        }
        val self = repo.circles.selfMemberId() ?: return
        // Simple: send to the first buddy. A circle is small by design (1–2 friends).
        repo.encouragement.send(self, buddies.first().memberId, text, System.currentTimeMillis())
        v.findViewById<EditText>(R.id.etEncourage).setText("")
        Toast.makeText(requireContext(), R.string.saved, Toast.LENGTH_SHORT).show()
        reload()
    }
}
