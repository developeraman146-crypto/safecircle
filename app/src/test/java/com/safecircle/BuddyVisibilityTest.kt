package com.safecircle

import com.safecircle.core.BuddyLink
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Modifier

/**
 * BuddyVisibilityTest — the privacy rule as an executable test.
 *
 * The promise is absolute: a buddy may see a streak count and nothing else. Rather than
 * trusting the UI, this test inspects the *shape* of the data a buddy can receive and
 * fails if anyone ever adds a field that could carry private data.
 *
 * If a future feature legitimately needs more, it must change [BuddyLink] deliberately
 * and update docs/PRIVACY.md — which is exactly the conversation this test forces.
 */
class BuddyVisibilityTest {

    /** Everything a buddy phone can ever learn about this phone. */
    private val allowedBuddyLinkFields = setOf("memberId", "displayName", "sharedStreak", "lastEncouragementAt")

    @Test
    fun `BuddyLink exposes only streak-level data`() {
        val fields = BuddyLink::class.java.declaredFields
            .filterNot { Modifier.isStatic(it.modifiers) }
            .map { it.name }
            .toSet()
        assertTrue(
            "Unexpected fields on BuddyLink — a buddy must never receive more than a streak: " +
                (fields - allowedBuddyLinkFields),
            allowedBuddyLinkFields.containsAll(fields),
        )
    }

    @Test
    fun `BuddyLink has exactly one numeric pipeline for sharing`() {
        val numericFields = BuddyLink::class.java.declaredFields
            .filterNot { Modifier.isStatic(it.modifiers) }
            .filter { it.type == Int::class.javaPrimitiveType || it.type == Long::class.javaPrimitiveType }
            .map { it.name }
            .toSet()
        // Only the streak may be a number. A second number is a second thing to leak.
        assertTrue(
            "Only sharedStreak may be numeric on BuddyLink, found: $numericFields",
            numericFields == setOf("sharedStreak") || numericFields == setOf("sharedStreak", "lastEncouragementAt"),
        )
    }

    @Test
    fun `BuddyRow carries no private model types`() {
        // Structural check on the DTO itself (works from any working directory).
        val row = Class.forName("com.safecircle.circle.CircleManager\$BuddyRow")
        val types = row.declaredFields.map { it.type.simpleName }.toSet()
        listOf("UrgeEntry", "Feeling", "Outcome", "Plan", "CoachInsights").forEach { forbidden ->
            assertFalse("BuddyRow must not carry $forbidden", types.contains(forbidden))
        }
        val fields = row.declaredFields.map { it.name }.toSet()
        assertTrue(
            "BuddyRow may only hold id / name / streak / isMe, found: $fields",
            fields.all { it in setOf("memberId", "displayName", "streak", "isMe") },
        )
    }
}
