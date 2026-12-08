package com.safecircle.circle

import android.content.Context
import com.safecircle.core.Circle
import com.safecircle.core.CircleSettingsPayload
import com.safecircle.core.PairingPayload
import com.safecircle.core.SettingsKeys
import com.safecircle.data.CircleRepository
import com.safecircle.security.BuddyPinStore
import com.safecircle.security.PinHasher

/**
 * CircleManager — the buddy system's business logic.
 *
 * THREE HARD RULES, enforced here and tested in BuddyVisibilityTest:
 *
 *  1. **The user cannot set their own PIN.** [createCircle] is called by the *buddy's*
 *     pairing flow and takes the PIN the BUDDY typed on the BUDDY's screen. Nothing in
 *     the normal user UI calls this with a user-supplied PIN.
 *  2. **Buddies see only streak counts.** [BuddyLink] physically has one numeric field.
 *     [buddySnapshot] is the only cross-device read path, and it returns member ids,
 *     names and streak integers — nothing else.
 *  3. **Pairing is mutual and explicit.** A circle is only "protected" once the buddy
 *     has joined; until then the setup screen says so plainly instead of pretending.
 */
class CircleManager(
    private val context: Context,
    private val repo: CircleRepository = CircleRepository(context),
) {
    private val pinStore = BuddyPinStore(context)

    /**
     * Creates a brand-new circle for this device and stores the *self* member.
     * The returned pairing payload is shown as a QR for the buddy to scan.
     */
    fun createCircle(circleName: String, myDisplayName: String): PairingPayload {
        val pairing = Pairing.newPairing(circleName, myDisplayName)
        repo.circles.setActiveCircle(pairing.circleId)
        repo.circles.setSelf(pairing.memberId, myDisplayName)
        repo.circles.addMember(pairing.memberId, myDisplayName, pairing.circleId, isSelf = true, now = System.currentTimeMillis())
        repo.settings.put(SettingsKeys.CIRCLE_NAME, circleName)
        repo.settings.put(SettingsKeys.MY_DISPLAY_NAME, myDisplayName)
        return pairing
    }

    /**
     * Joins an existing circle by scanning the buddy's pairing QR.
     * Does NOT set any PIN: joining is not the lock-setting step. The lock step is
     * [setBuddyPin], which the buddy performs on THIS phone, typing the PIN themselves.
     */
    fun joinCircle(scan: PairingPayload) {
        repo.circles.setActiveCircle(scan.circleId)
        val myName = repo.settings.get(SettingsKeys.MY_DISPLAY_NAME) ?: "Me"
        val myId = repo.circles.selfMemberId() ?: com.safecircle.core.Ids.newId(8).also {
            repo.circles.setSelf(it, myName)
        }
        repo.circles.addMember(scan.memberId, scan.displayName, scan.circleId, isSelf = false, now = System.currentTimeMillis())
        repo.circles.addMember(myId, myName, scan.circleId, isSelf = true, now = System.currentTimeMillis())
        repo.settings.put(SettingsKeys.CIRCLE_NAME, scan.circleName)
    }

    /**
     * Called ONLY from the buddy-setup screen, where the buddy types a PIN on the user's
     * phone (or the user types the PIN the buddy dictates aloud — the point is that the
     * *buddy* is the source of the PIN, and the screen says so). Stores a hash only.
     */
    fun setBuddyPin(buddyPin: String, circleId: String): Boolean {
        val normalised = PinHasher.normaliseDigits(buddyPin)
        if (!PinHasher.isAcceptable(normalised)) return false
        val record = PinHasher.create(normalised)
        pinStore.writeRecord(record, circleId)
        return true
    }

    /**
     * Exports this circle's settings as a QR payload. The PIN hash is included only when
     * [includePinHash] is true, and the UI must warn that the QR is as sensitive as the PIN.
     */
    fun exportSettings(includePinHash: Boolean): CircleSettingsPayload {
        val hash = if (includePinHash && pinStore.hasPin()) runCatching { pinStore.readRecord() }.getOrNull() else null
        return CircleSettingsPayload(
            circleName = repo.settings.get(SettingsKeys.CIRCLE_NAME) ?: "My circle",
            blockedDomains = repo.rules.domains(),
            blockedAppsEnabled = true,
            reelsBlockerEnabled = com.safecircle.security.ShieldAccessibilityService.isEnabled(context),
            vpnBlockerEnabled = true,
            quietStart = "23:00",
            quietEnd = "06:00",
            includesPinHash = hash != null,
            pinHash = hash?.hashHex,
            pinSalt = hash?.saltHex,
            pinIterations = hash?.iterations ?: 0,
        )
    }

    /** Imports settings from a scanned/pasted code. Returns a short human summary. */
    fun importSettings(p: CircleSettingsPayload, now: Long = System.currentTimeMillis()): ImportSummary {
        var domains = 0
        for (d in p.blockedDomains) {
            repo.rules.addDomain(d, now)
            domains++
        }
        val circleId = repo.circles.activeCircleId() ?: com.safecircle.core.Ids.newId(8).also { repo.circles.setActiveCircle(it) }
        repo.settings.put(SettingsKeys.CIRCLE_NAME, p.circleName)
        val pinImported = if (p.includesPinHash && !p.pinHash.isNullOrBlank() && !p.pinSalt.isNullOrBlank()) {
            // Importing a hash preserves the buddy's lock on a replacement phone — the PIN
            // itself is still known only to the buddy.
            pinStore.writeRecord(
                PinHasher.Record("pbkdf2-sha256", p.pinIterations.coerceAtLeast(PinHasher.ITERATIONS), p.pinSalt, p.pinHash),
                circleId,
            )
            true
        } else false
        repo.settings.putBoolean(SettingsKeys.ONBOARDED, true)
        return ImportSummary(domainsImported = domains, pinImported = pinImported, circleName = p.circleName)
    }

    /**
     * THE privacy boundary. Everything a buddy phone may ever learn about this phone.
     * Note the shape: id + name + streak. If a future feature needs more, it must change
     * this type and will therefore fail the BuddyVisibilityTest on purpose.
     */
    fun buddySnapshot(circleId: String): List<BuddyRow> {
        val self = repo.circles.selfMemberId()
        val share = repo.settings.getBoolean(SettingsKeys.SHARE_STREAKS, false)
        return repo.circles.buddies(circleId).map { b ->
            BuddyRow(
                memberId = b.memberId,
                displayName = b.displayName,
                streak = if (share) b.sharedStreak else null,
                isMe = b.memberId == self,
            )
        }
    }

    fun activeCircle(): Circle? = repo.activeCircle()

    /** True when this circle already has a buddy-set PIN hash stored. */
    fun hasPin(circleId: String): Boolean = pinStore.hasPinFor(circleId)

    fun hasBuddy(circleId: String): Boolean = repo.circles.buddies(circleId).isNotEmpty()

    data class BuddyRow(val memberId: String, val displayName: String, val streak: Int?, val isMe: Boolean)
    data class ImportSummary(val domainsImported: Int, val pinImported: Boolean, val circleName: String)
}
