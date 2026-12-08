package com.safecircle

import com.safecircle.core.Dates
import com.safecircle.domain.MicroExercises
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Time parsing, app-block windows, and the deterministic daily exercise. */
class DatesAndRulesTest {

    @Test
    fun `hh mm parsing is strict`() {
        assertEquals(0, Dates.parseHhMm("00:00"))
        assertEquals(23 * 60 + 59, Dates.parseHhMm("23:59"))
        assertEquals(6 * 60, Dates.parseHhMm("06:00"))
        assertNull(Dates.parseHhMm("24:00"))
        assertNull(Dates.parseHhMm("12:60"))
        assertNull(Dates.parseHhMm("noon"))
        assertNull(Dates.parseHhMm("12"))
    }

    @Test
    fun `hh mm round trips`() {
        for (m in listOf(0, 1, 359, 720, 1439)) {
            assertEquals(m, Dates.parseHhMm(Dates.formatHhMm(m)))
        }
        // Values outside a day wrap instead of crashing.
        assertEquals("00:30", Dates.formatHhMm(1470))
        assertEquals("23:30", Dates.formatHhMm(-30))
    }

    @Test
    fun `app block window that wraps midnight`() {
        val browsersAtNight = com.safecircle.data.BlockedApp(
            packageName = "com.android.chrome",
            label = "Chrome",
            startMinute = 23 * 60,
            endMinute = 6 * 60,
            enabled = true,
        )
        assertTrue(browsersAtNight.activeAt(23 * 60))    // 23:00
        assertTrue(browsersAtNight.activeAt(0))          // midnight
        assertTrue(browsersAtNight.activeAt(5 * 60 + 59)) // 05:59
        assertFalse(browsersAtNight.activeAt(6 * 60 + 1)) // 06:01
        assertFalse(browsersAtNight.activeAt(12 * 60))    // noon
    }

    @Test
    fun `all day block is all day`() {
        val app = com.safecircle.data.BlockedApp("x", "X", 0, 1439, true)
        for (m in 0..1439 step 60) assertTrue(app.activeAt(m))
    }

    @Test
    fun `disabled block never fires`() {
        val app = com.safecircle.data.BlockedApp("x", "X", 0, 1439, false)
        assertFalse(app.activeAt(720))
    }

    @Test
    fun `blocked app decision matches the rule window exactly`() {
        val rules = listOf(
            com.safecircle.data.BlockedApp("com.browser", "Browser", 23 * 60, 6 * 60, true),
            com.safecircle.data.BlockedApp("com.game", "Game", 0, 1439, false),
        )
        fun blocked(pkg: String, minute: Int) =
            rules.any { it.packageName == pkg && it.activeAt(minute) }

        assertTrue(blocked("com.browser", 23 * 60 + 30))
        assertFalse(blocked("com.browser", 12 * 60))
        assertFalse("disabled rules never block", blocked("com.game", 12 * 60))
        assertFalse("unknown packages never block", blocked("com.other", 23 * 60 + 30))
    }

    @Test
    fun `daily exercise is stable per day and rotates across days`() {
        val today = MicroExercises.forDay("2025-12-08")
        val again = MicroExercises.forDay("2025-12-08")
        assertEquals(today.id, again.id)
        val week = (1..7).map { MicroExercises.forDay("2025-12-0$it").id }.toSet()
        assertTrue("week should show more than one exercise", week.size > 1)
    }

    @Test
    fun `every exercise has both languages`() {
        MicroExercises.ALL.forEach { ex ->
            assertTrue("${ex.id} missing English", ex.en.isNotBlank())
            assertTrue("${ex.id} missing Bengali", ex.bn.isNotBlank())
            assertTrue("${ex.id} too long for 30 seconds", ex.en.length < 160)
        }
    }

    @Test
    fun `at least one exercise of every kind exists`() {
        val kinds = MicroExercises.ALL.map { it.kind }.toSet()
        assertTrue(kinds.containsAll(com.safecircle.core.MicroExercise.Kind.entries.toSet()))
    }
}
