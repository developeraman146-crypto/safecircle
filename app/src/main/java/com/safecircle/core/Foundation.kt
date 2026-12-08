package com.safecircle.core

import java.security.SecureRandom
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * Clock abstraction so that "what time is it" is testable and so that every
 * time-based decision (urge windows, quiet hours, nudges) goes through one place.
 */
fun interface Clock {
    fun nowMillis(): Long
    fun zoneId(): java.time.ZoneId = java.time.ZoneId.systemDefault()
}

/** Default clock for production. */
object SystemClock : Clock {
    override fun nowMillis(): Long = System.currentTimeMillis()
}

/** Deterministic clock for tests. */
class FixedClock(private var millis: Long, private val zone: java.time.ZoneId = java.time.ZoneId.of("UTC")) : Clock {
    override fun nowMillis(): Long = millis
    override fun zoneId(): java.time.ZoneId = zone
    fun advance(byMillis: Long) { millis += byMillis }
    fun set(m: Long) { millis = m }
}

/** Small id helpers. Ids are random hex strings; they contain no device identifiers. */
object Ids {
    private val rng = SecureRandom()

    fun newId(bytes: Int = 12): String {
        val b = ByteArray(bytes)
        rng.nextBytes(b)
        return b.joinToString("") { "%02x".format(it) }
    }

    /** 6-digit numeric token for the buddy confirmation phrase. */
    fun shortCode(digits: Int = 6): String {
        val sb = StringBuilder(digits)
        repeat(digits) { sb.append(rng.nextInt(10)) }
        return sb.toString()
    }
}

/** Date/time helpers shared by the coach and streak logic. */
object Dates {
    private val iso: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE

    fun today(zone: java.time.ZoneId): String = LocalDate.now(zone).format(iso)

    fun dateOf(millis: Long, zone: java.time.ZoneId): String =
        java.time.Instant.ofEpochMilli(millis).atZone(zone).toLocalDate().format(iso)

    fun hourOf(millis: Long, zone: java.time.ZoneId): Int =
        java.time.Instant.ofEpochMilli(millis).atZone(zone).hour

    fun minuteOfDay(millis: Long, zone: java.time.ZoneId): Int {
        val t: LocalTime = java.time.Instant.ofEpochMilli(millis).atZone(zone).toLocalTime()
        return t.hour * 60 + t.minute
    }

    fun startOfDay(millis: Long, zone: java.time.ZoneId): Long =
        java.time.Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()
            .atStartOfDay(zone).toInstant().toEpochMilli()

    /** Parses "HH:mm" to minutes-of-day, returns null when malformed. */
    fun parseHhMm(s: String): Int? {
        val parts = s.split(":")
        if (parts.size != 2) return null
        val h = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        if (h !in 0..23 || m !in 0..59) return null
        return h * 60 + m
    }

    fun formatHhMm(minutesOfDay: Int): String {
        val m = ((minutesOfDay % 1440) + 1440) % 1440
        return "%02d:%02d".format(m / 60, m % 60)
    }
}
