package com.safecircle.core

/**
 * Pure data models. No Android types here so the whole domain layer is unit-testable
 * on the JVM (`./gradlew test`) — see app/src/test/java/com/safecircle.
 */

/** The six one-tap feelings from the urge log. No typing, ever. */
enum class Feeling(val key: String, val emoji: String) {
    BORED("bored", "😐"),
    LONELY("lonely", "🫂"),
    STRESSED("stressed", "😖"),
    TIRED("tired", "😴"),
    ANGRY("angry", "😤"),
    SAD("sad", "😢");

    companion object {
        fun fromKey(k: String?): Feeling? = entries.firstOrNull { it.key == k }
    }
}

/** What the user did when an urge arrived. */
enum class Outcome(val key: String) {
    /** "I did it" — the when-then action was completed. */
    DELAYED("delayed"),

    /** The urge passed by itself, no action taken. */
    PASSED("passed"),

    /** A slip. Logged without judgement; the next nudge uses it to adjust. */
    SLIPPED("slipped");

    companion object {
        fun fromKey(k: String?): Outcome? = entries.firstOrNull { it.key == k }
    }
}

/** A single urge-log row. Stored on-device only — see DbContract. */
data class UrgeEntry(
    val id: Long = 0,
    val createdAt: Long,
    val feeling: Feeling,
    val action: String?,        // e.g. "cold_water", "call_buddy", "breath"
    val outcome: Outcome,
    val note: String? = null,   // optional, user-controlled free text; never required
)

/** The user's own plan and their own words (private, never shared). */
data class Plan(
    val whenThen: String = DEFAULT_ACTION_KEY,
    val values: String = "",          // "why" — user's own words
    val callBuddyEnabled: Boolean = true,
) {
    companion object {
        /** Default when-then action shipped with v1: splash cold water. */
        const val DEFAULT_ACTION_KEY = "cold_water"
    }
}

/** Which interventions exist. Keys are stable; labels live in strings.xml. */
data class Intervention(val key: String, val titleEn: String, val titleBn: String) {
    companion object {
        val ALL = listOf(
            Intervention("cold_water", "Splash cold water on my face", "মুখে ঠান্ডা পানি দিন"),
            Intervention("call_buddy", "Call my buddy", "বন্ধুকে কল করুন"),
            Intervention("breath", "10 slow breaths", "১০টি ধীরে শ্বাস"),
            Intervention("walk", "Step outside for 2 minutes", "২ মিনিট বাইরে হাঁটুন"),
            Intervention("water_drink", "Drink a glass of water", "এক গ্লাস পানি পান করুন"),
            Intervention("micro", "Today's tiny exercise", "আজকের ছোট অনুশীলন"),
        )

        fun byKey(key: String?): Intervention = ALL.firstOrNull { it.key == key } ?: ALL.first()
    }
}

/**
 * A buddy link inside a circle.
 *
 * PRIVACY: [sharedStreak] is the ONLY thing a buddy may see about this device.
 * There is deliberately no field here that could carry a feeling, a site, an action,
 * or any free text — the data model itself makes the privacy rule hard to break.
 */
data class BuddyLink(
    val memberId: String,
    val displayName: String,
    val sharedStreak: Int,
    val lastEncouragementAt: Long? = null,
)

/** A friendship circle. Each circle is fully independent: own buddies, own PINs, own rules. */
data class Circle(
    val id: String,
    val name: String,
    val isActive: Boolean = false,
    val buddyPairCode: String? = null, // short human-readable code for the pairing phrase
)

/** What a QR code carries when two phones pair. Contains no personal data beyond names. */
data class PairingPayload(
    val v: Int = 1,
    val circleId: String,
    val circleName: String,
    val memberId: String,
    val displayName: String,
    /** Salt for the pairing check value. NOT a PIN. PINs never travel in QR codes. */
    val check: String,
)

/** What a QR/export code carries when moving a circle's *settings* to a new phone. */
data class CircleSettingsPayload(
    val v: Int = 1,
    val circleName: String,
    val blockedDomains: List<String>,
    val blockedAppsEnabled: Boolean,
    val reelsBlockerEnabled: Boolean,
    val vpnBlockerEnabled: Boolean,
    val quietStart: String,
    val quietEnd: String,
    /** True when the payload also carries the buddy PIN hash so a replacement phone keeps the lock. */
    val includesPinHash: Boolean = false,
    val pinHash: String? = null,
    val pinSalt: String? = null,
    val pinIterations: Int = 0,
)

/** Smart-nudge bookkeeping (all on-device). */
data class NudgeState(
    val lastLateNightNudgeDay: String? = null,
    val lastIdleNudgeAt: Long? = null,
    val lastUseAt: Long? = null,
)

/** A single day's micro-exercise. The list is fixed and content-reviewed; the "today" pick is deterministic. */
data class MicroExercise(
    val id: String,
    val kind: Kind,
    val en: String,
    val bn: String,
) {
    enum class Kind { RECALL, ACTION, PLAN }
}

/** Coach learning snapshots, computed on-device from the urge log. */
data class CoachInsights(
    val totalUrges: Int,
    /** Minutes-of-day windows where urges cluster, e.g. [1380, 60] = late night. */
    val urgentWindows: List<IntRange>,
    /** feeling -> how often it predicts a slip. */
    val triggerRisk: Map<Feeling, Double>,
    /** action key -> success rate (delayed + passed) / total. */
    val interventionSuccess: Map<String, Double>,
    /** The single best-performing intervention for this user, if any data exists. */
    val bestIntervention: String?,
    /** The hour at which the pre-urge nudge should fire (a little before the usual window). */
    val nudgeMinuteOfDay: Int?,
)

/** Result of the buddy PIN gate — a sealed type so callers cannot ignore a refusal. */
sealed interface GateResult {
    data object Unlocked : GateResult
    data class Denied(val reason: Reason, val waitSeconds: Int = 0) : GateResult

    enum class Reason { NO_PIN_SET, WRONG_PIN, COOLDOWN, LOCKED_OUT, NO_BUDDY }
}
