package com.safecircle.security

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Button
import android.widget.TextView
import com.safecircle.R

/**
 * Reels / Shorts blocker.
 *
 * HOW IT WORKS, AND WHAT IT CAN SEE — this is the most privacy-sensitive component in
 * the app, so the rules are hard-coded here and stated in docs/PRIVACY.md:
 *
 *  * It listens for window changes and inspects the *view-id resource names* of the
 *    foreground app. View ids are compile-time identifiers (e.g. "reel_viewer",
 *    "shorts_player"), never user content.
 *  * It is restricted by accessibilityService_config.xml to the three packages named in
 *    that file (Instagram, Facebook, YouTube). Android enforces that allowlist itself.
 *  * It reads NO text fields, NO messages, NO keystrokes. `canRetrieveWindowContent` is
 *    necessary to walk the view hierarchy, but text extraction is never performed here.
 *  * When a Reels/Shorts surface is detected it shows a calm, dismissible overlay with a
 *    pause and a nudge towards the when-then plan. It does not force-close the app,
 *    because a fight with the OS feels like punishment; the pause is the intervention.
 *
 * What it deliberately cannot do: see which reels you watched, save anything, or report
 * anything. Google Play would require a prominent-disclosure screen for this service;
 * sideloaded builds show the same disclosure during onboarding (see ShieldConsentActivity).
 */
class ShieldAccessibilityService : AccessibilityService() {

    private var overlay: View? = null
    private var wm: WindowManager? = null
    private var lastShownAt = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val e = event ?: return
        if (e.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            e.eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        ) return

        val pkg = e.packageName?.toString() ?: return
        if (pkg !in WATCHED_PACKAGES) return
        if (!isEnabled()) return

        val ids = collectViewIds(e)
        val onReels = ids.any { id -> REEL_HINTS.any { id.contains(it, ignoreCase = true) } }
        if (!onReels) {
            hideOverlay()
            return
        }

        // Rate-limit the overlay so it appears once per visit, not on every content change.
        val now = System.currentTimeMillis()
        if (now - lastShownAt < COOLDOWN_MS) return
        lastShownAt = now
        showOverlay(pkg)
    }

    private fun isEnabled(): Boolean = runCatching {
        getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(KEY_ENABLED, true)
    }.getOrDefault(true)

    /** Collects view-id resource *names* only. Never text, never hints from content. */
    private fun collectViewIds(e: AccessibilityEvent): List<String> {
        val out = ArrayList<String>(8)
        val node = runCatching { e.source }.getOrNull()
        if (node != null) {
            walk(node, out, 0)
            runCatching { node.recycle() }
        }
        // Also include the event's own content description id if the framework supplied one.
        runCatching {
            e.contentDescription?.toString()?.let { if (it.startsWith("id/")) out.add(it) }
        }
        return out
    }

    private fun walk(node: android.view.accessibility.AccessibilityNodeInfo, out: MutableList<String>, depth: Int) {
        if (depth > MAX_DEPTH) return
        runCatching {
            val id = node.viewIdResourceName
            if (id != null) out.add(id)
            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                walk(child, out, depth + 1)
                runCatching { child.recycle() }
            }
        }
    }

    private fun showOverlay(pkg: String) {
        if (overlay != null) return
        val wm = this.wm ?: return
        if (!android.provider.Settings.canDrawOverlays(this)) return
        val view = runCatching {
            LayoutInflater.from(this).inflate(R.layout.overlay_reels_pause, null)
        }.getOrNull() ?: return

        view.findViewById<TextView>(R.id.tvPauseTitle)?.text = getString(R.string.reels_pause_title)
        view.findViewById<TextView>(R.id.tvPauseBody)?.text = getString(R.string.reels_pause_body)
        view.findViewById<Button>(R.id.btnPauseOk)?.setOnClickListener { hideOverlay() }
        view.findViewById<Button>(R.id.btnPausePlan)?.setOnClickListener {
            hideOverlay()
            val i = Intent(this, com.safecircle.ui.UrgeMomentActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(i)
        }

        val type = if (Build.VERSION.SDK_INT >= 26) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM
        }
        runCatching { wm.addView(view, params) }
        overlay = view
    }

    private fun hideOverlay() {
        val v = overlay ?: return
        runCatching { wm?.removeView(v) }
        overlay = null
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        hideOverlay()
        super.onDestroy()
    }

    companion object {
        private const val PREFS = "safecircle_shield"
        const val KEY_ENABLED = "reels_blocker_enabled"
        private const val COOLDOWN_MS = 30_000L
        private const val MAX_DEPTH = 12

        /**
         * Must stay in sync with res/xml/accessibility_service_config.xml: Android restricts
         * the service to these packages, and this check is a second, in-code guard.
         */
        val WATCHED_PACKAGES = setOf(
            "com.instagram.android",
            "com.facebook.katana",
            "com.facebook.lite",
            "com.google.android.youtube",
        )

        /**
         * View-id substrings that identify a short-form video surface. Conservative on
         * purpose: false positives would annoy, so each hint is a known, stable id fragment.
         */
        val REEL_HINTS = listOf(
            "reel", "clips_unit", "clips_viewer", "shorts", "reel_viewer", "video_feed",
            "feed_reels", "short_video",
        )

        fun setEnabled(context: Context, enabled: Boolean) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_ENABLED, enabled).apply()
        }

        fun isEnabled(context: Context): Boolean =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, true)
    }
}
