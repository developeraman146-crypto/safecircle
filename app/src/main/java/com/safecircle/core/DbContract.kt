package com.safecircle.core

/**
 * Where SafeCircle stores its data.
 *
 * PRIVACY-CRITICAL — read this before changing it.
 *
 * Every table in this database is *on-device only*. The database file lives in the app's
 * private data directory (`/data/data/com.safecircle/databases/`), which no other app can
 * read on a non-rooted device. Nothing here is ever uploaded: the app does not even hold
 * the INTERNET permission (see AndroidManifest.xml).
 *
 * What is stored:
 *   feeling      — urge log: one of bored / lonely / stressed / tired / angry / sad
 *   exercise     — daily micro-exercise completions
 *   plan         — the user's when-then plan + their own values (private words)
 *   encourage    — encouragement notes exchanged inside a circle (only visible to buddies)
 *   settings     — key/value: language, theme, feature toggles
 *   streak       — per-member delay streak counters
 *   circle_member— device ids + display names inside the local circle
 *   buddy_pin    — buddy-held unlock PIN *hash* (never the PIN itself)
 *   blocked_app / blocked_domain — the user's own rules
 *   coach_event  — the on-device coach's learning ledger
 *   nudge        — smart-nudge bookkeeping
 *   received_streak — a buddy's streak, as shared by QR and nothing else (one integer + day)
 *
 * What is NOT stored anywhere:
 *   browsing history, visited URLs, page content, contacts, location, IMEI, advertising id.
 */
object DbContract {
    const val DB_NAME = "safecircle.db"
    const val DB_VERSION = 2

    const val T_FEELING = "feeling"
    const val T_EXERCISE = "exercise"
    const val T_PLAN = "plan"
    const val T_ENCOURAGE = "encourage"
    const val T_SETTINGS = "settings"
    const val T_STREAK = "streak"
    const val T_MEMBER = "circle_member"
    const val T_BUDDY_PIN = "buddy_pin"
    const val T_BLOCKED_APP = "blocked_app"
    const val T_BLOCKED_DOMAIN = "blocked_domain"
    const val T_COACH_EVENT = "coach_event"
    const val T_NUDGE = "nudge"
    const val T_RECEIVED_STREAK = "received_streak"
}
