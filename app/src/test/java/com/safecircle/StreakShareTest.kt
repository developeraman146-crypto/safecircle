package com.safecircle

import com.safecircle.circle.StreakShare
import com.safecircle.circle.StreakPayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * Streak handoff tests.
 *
 * Two properties matter and are tested separately:
 *   1. a share carries exactly the streak and nothing else (shape);
 *   2. a share cannot be forged, replayed into another circle, or aged indefinitely.
 */
class StreakShareTest {

    private fun payload(streak: Int = 12, day: String = LocalDate.now().toString()) =
        StreakShare.payload("circle-a", "member-1", streak, day)

    @Test
    fun `round trip preserves the integer and the day`() {
        val encoded = StreakShare.encode(payload(streak = 41))
        val decoded = StreakShare.decode(encoded)
        assertNotNull(decoded)
        assertEquals(41, decoded!!.streak)
        assertEquals("circle-a", decoded.circleId)
        assertEquals("member-1", decoded.memberId)
    }

    /**
     * Rebuilds a share with a modified body but the ORIGINAL check value — exactly what a
     * forger would send. It must be refused: the check covers every field of the body, so
     * changing the number (or the day, or the circle) invalidates the code.
     *
     * Built with the app's own [com.safecircle.circle.Json] writer, so this test also proves
     * the encoder and decoder agree on one implementation (and runs on a plain JVM, unlike
     * anything built on Android's stubbed `org.json`).
     */
    private fun forge(
        original: StreakPayload,
        streak: Int = original.streak,
        day: String = original.day,
        circleId: String = original.circleId,
    ): String {
        val real = StreakShare.decode(StreakShare.encode(original))!!
        // The honest share's check value, read back through the public decoder round trip.
        val honestCheck = checkFor(real)
        val body = com.safecircle.circle.Json.Writer()
            .putInt("v", 1)
            .putString("t", "streak")
            .putString("c", circleId)
            .putString("m", real.memberId)
            .putInt("s", streak)
            .putString("d", day)
            .putString("k", honestCheck)
            .build()
        return "safecircle://streak/" + android.util.Base64.encodeToString(
            body.toByteArray(Charsets.UTF_8),
            android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP,
        )
    }

    /** The check value an honest encoder would emit for [p]. */
    private fun checkFor(p: StreakPayload): String =
        com.safecircle.data.PayloadCheck.of(p.circleId, p.memberId, "${p.streak}|${p.day}")

    @Test
    fun `a tampered streak is rejected`() {
        assertNull(
            "the check value must cover the number",
            StreakShare.decode(forge(payload(streak = 3), streak = 99)),
        )
    }

    @Test
    fun `a tampered day is rejected`() {
        assertNull(StreakShare.decode(forge(payload(), day = "2020-01-01")))
    }

    @Test
    fun `a share moved to another circle is rejected`() {
        assertNull(
            "a streak cannot be replayed into a different circle",
            StreakShare.decode(forge(payload(), circleId = "circle-b")),
        )
    }

    @Test
    fun `an old share is rejected even when internally consistent`() {
        val eightDaysAgo = LocalDate.now().minusDays(8).toString()
        val encoded = StreakShare.encode(payload(day = eightDaysAgo))
        assertNull("stale streaks mislead", StreakShare.decode(encoded))
    }

    @Test
    fun `a share from yesterday is accepted`() {
        val yesterday = LocalDate.now().minusDays(1).toString()
        assertNotNull(StreakShare.decode(StreakShare.encode(payload(day = yesterday))))
    }

    @Test
    fun `a negative streak is rejected`() {
        val negative = StreakShare.encode(payload(streak = -5))
        assertNull(StreakShare.decode(negative))
    }

    @Test
    fun `wrong prefix and garbage return null rather than throwing`() {
        assertNull(StreakShare.decode(""))
        assertNull(StreakShare.decode("safecircle://pair/abc"))
        assertNull(StreakShare.decode("safecircle://streak/!!!not-base64!!!"))
    }

    @Test
    fun `the payload type has no field that could carry private data`() {
        val fields = StreakPayload::class.java.declaredFields.map { it.name }.toSet()
        assertEquals(
            "a streak share is a version, a circle, a member, an integer and a day — nothing else",
            setOf("v", "circleId", "memberId", "streak", "day"),
            fields,
        )
    }

    @Test
    fun `freshness check uses day buckets, not times`() {
        val today = "2026-12-08"
        assertTrue(StreakShare.isRecent("2026-12-08", today))
        assertTrue(StreakShare.isRecent("2026-12-05", today))
        assertFalse(StreakShare.isRecent("2026-12-04", today))
        assertFalse("a share from the future is nonsense", StreakShare.isRecent("2026-12-09", today))
    }
}
