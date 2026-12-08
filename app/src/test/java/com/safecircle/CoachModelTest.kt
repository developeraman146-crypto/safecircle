package com.safecircle

import com.safecircle.coach.CoachModel
import com.safecircle.core.Feeling
import com.safecircle.core.Outcome
import com.safecircle.core.UrgeEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Coach model tests.
 *
 * The coach's learning must be (a) explainable and (b) unable to over-fit a single night.
 * Every number below is computed from a synthetic urge log built in UTC so the test is
 * deterministic on any machine.
 */
class CoachModelTest {

    private val zone: ZoneId = ZoneId.of("UTC")

    private fun at(dayOffset: Long, hour: Int, minute: Int = 0): Long =
        LocalDate.of(2025, 1, 1).plusDays(dayOffset)
            .atTime(LocalTime.of(hour, minute))
            .atZone(zone).toInstant().toEpochMilli()

    private fun entry(day: Long, hour: Int, feeling: Feeling, action: String?, outcome: Outcome) =
        UrgeEntry(createdAt = at(day, hour), feeling = feeling, action = action, outcome = outcome)

    @Test
    fun `empty log produces no claims`() {
        val insights = CoachModel.analyse(emptyList(), zone)
        assertEquals(0, insights.totalUrges)
        assertTrue(insights.urgentWindows.isEmpty())
        assertEquals(null, insights.nudgeMinuteOfDay)
    }

    @Test
    fun `late night cluster is found and wraps midnight`() {
        // A real late-night cluster: 23:00, 00:00 and 01:00 on six evenings.
        val log = (0L until 6L).flatMap { d ->
            listOf(
                entry(d, 23, Feeling.BORED, "cold_water", Outcome.DELAYED),
                entry(d, 0, Feeling.BORED, "cold_water", Outcome.DELAYED),
                entry(d, 1, Feeling.BORED, "cold_water", Outcome.DELAYED),
            )
        }
        val insights = CoachModel.analyse(log, zone)
        assertTrue("expected at least one window", insights.urgentWindows.isNotEmpty())
        // It must be ONE window containing 23, 0 and 1 — not two windows split at midnight.
        val w = insights.urgentWindows.first()
        assertTrue(CoachModel.windowContains(w, 23))
        assertTrue(CoachModel.windowContains(w, 0))
        assertTrue(CoachModel.windowContains(w, 1))
        assertEquals("a single late-night window", 1, insights.urgentWindows.size)
    }

    @Test
    fun `nudge fires before the usual window`() {
        val log = (0L until 6L).map { d -> entry(d, 22, Feeling.STRESSED, "cold_water", Outcome.DELAYED) }
        val insights = CoachModel.analyse(log, zone)
        assertEquals(22 * 60 - CoachModel.NUDGE_LEAD_MINUTES, insights.nudgeMinuteOfDay)
    }

    @Test
    fun `best intervention is the one that actually worked`() {
        val log = buildList {
            repeat(5) { add(entry(it.toLong(), 21, Feeling.LONELY, "cold_water", Outcome.DELAYED)) }
            repeat(5) { add(entry(it.toLong(), 21, Feeling.LONELY, "walk", Outcome.SLIPPED)) }
        }
        val insights = CoachModel.analyse(log, zone)
        assertEquals("cold_water", insights.bestIntervention)
        val water = insights.interventionSuccess.getValue("cold_water")
        val walk = insights.interventionSuccess.getValue("walk")
        assertTrue(water > walk)
    }

    @Test
    fun `a single bad night does not brand a feeling`() {
        // 9 calm evenings, 1 stressful slip.
        val log = buildList {
            repeat(9) { add(entry(it.toLong(), 20, Feeling.BORED, "cold_water", Outcome.DELAYED)) }
            add(entry(9, 20, Feeling.STRESSED, null, Outcome.SLIPPED))
        }
        val insights = CoachModel.analyse(log, zone)
        // Stress must NOT be reported as a high-confidence trigger from one sample.
        // With the documented prior of 3, one slip reads as 4/7 = 0.571, below the 0.6
        // line at which the coach is allowed to speak. The coach stays quiet.
        val stress = insights.triggerRisk[Feeling.STRESSED] ?: 0.0
        assertTrue("smoothed risk must stay below the speaking line", stress < CoachModel.TRIGGER_CONFIDENCE)
        assertEquals(null, com.safecircle.coach.CoachScript.triggerInsight(Feeling.STRESSED, stress))
    }

    @Test
    fun `steady stress across many nights does become a trigger`() {
        val log = buildList {
            repeat(10) { add(entry(it.toLong(), 20, Feeling.STRESSED, "cold_water", Outcome.SLIPPED)) }
            repeat(10) { add(entry(it.toLong(), 9, Feeling.BORED, "cold_water", Outcome.DELAYED)) }
        }
        val insights = CoachModel.analyse(log, zone)
        val top = insights.triggerRisk.entries.first()
        assertEquals(Feeling.STRESSED, top.key)
        assertTrue(top.value > 0.5)
    }

    @Test
    fun `learning uses only local data and is deterministic`() {
        val log = (0L until 12L).map { d ->
            entry(d, 22, Feeling.TIRED, "cold_water", if (d % 3 == 0L) Outcome.SLIPPED else Outcome.DELAYED)
        }
        val a = CoachModel.analyse(log, zone)
        val b = CoachModel.analyse(log, zone)
        assertEquals(a, b)
        assertNotNull(a.bestIntervention)
    }

    @Test
    fun `window formatting reads like a human wrote it`() {
        assertEquals("22:00–23:00", CoachModel.describeWindow(22..22))
        assertEquals("23:00–02:00", CoachModel.describeWindow(23..1))
    }
}
