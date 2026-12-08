package com.safecircle.core

/**
 * Every settings key the app writes, in one place. An auditor can grep this file and see
 * the complete set of persisted preferences — there are no hidden flags elsewhere.
 */
object SettingsKeys {
    const val LANGUAGE = "app_language"
    const val THEME = "theme"
    const val RESOLVER = "family_resolver"

    const val ONBOARDED = "onboarded"
    const val GUARDIAN_RUNNING = "guardian_running"
    const val COACH_NUDGES = "coach_nudges_enabled"
    const val SMART_NUDGES = "smart_nudges_enabled"

    const val CIRCLE_NAME = "circle_name"
    const val MY_DISPLAY_NAME = "my_display_name"

    const val LAST_GUARD_TICK = "last_guardian_tick"
    const val LAST_DNS_STATE = "last_dns_state"
    const val LAST_VPN_STATE = "last_vpn_state"
    const val LAST_DNS_ALERT = "last_dns_alert_at"
    const val LAST_URGE_OPENED = "last_urge_opened"

    const val EXERCISE_LAST_DAY = "exercise_last_day"
    const val SHIELD_CONSENT = "shield_consent_shown"

    /** Consent switch: share streak counts with buddies. OFF by default (opt-in, explicit). */
    const val SHARE_STREAKS = "share_streaks_with_buddies"
}
