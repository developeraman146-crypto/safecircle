package com.safecircle.security

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast

/**
 * Uninstall protection — Device Admin.
 *
 * WHY THIS EXISTS: the core rule says the user may not remove their own protection.
 * A Device Admin with `USES_POLICY_FORCE_LOCK` / `WATCH_LOGIN` keeps Android's
 * "Deactivate device admin" flow, and therefore the app's uninstall, behind an explicit
 * system dialog the buddy controls (see docs/PRIVACY.md, "What the PIN cannot do").
 *
 * WHAT IT DELIBERATELY DOES NOT DO: this admin requests no wipe, no password policy, no
 * camera/screen-lock disable rights and no device-owner privileges. The XML in
 * res/xml/device_admin_receiver.xml lists exactly the policies in use.
 *
 * When the user (or the buddy) asks to deactivate, Android shows the system warning;
 * SafeCircle cannot intercept that dialog. That is why [deactivationRequested] exists:
 * it records the intent so the circle is told "the lock was removed" and the buddy can
 * re-pair. Friction and honesty, not hidden surveillance.
 */
class SafeCircleDeviceAdmin : DeviceAdminReceiver() {

    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
        Toast.makeText(context, com.safecircle.R.string.admin_enabled_toast, Toast.LENGTH_LONG).show()
    }

    /**
     * Called when Android is about to remove the admin (the user's action). There is no
     * way to veto this from a normal app; returning normally lets it proceed. We only
     * record it so the guardian can show "protection was removed".
     */
    override fun onDisableRequested(context: Context, intent: Intent): CharSequence {
        // This string is shown inside the system's own confirmation dialog.
        return context.getString(com.safecircle.R.string.admin_disable_warning)
    }

    override fun onDisabled(context: Context, intent: Intent) {
        super.onDisabled(context, intent)
        deactivationRequested(context)
    }

    companion object {
        fun deactivationRequested(context: Context) {
            val prefs = context.applicationContext
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            prefs.edit().putBoolean(KEY_DISABLED, true).apply()
            com.safecircle.core.GuardianNotifier.notifyProtectionRemoved(context)
        }
    }
}

/** Small holder for the deactivation flag (kept out of the private DB on purpose: it is a status flag, not user data). */
private const val PREFS = "safecircle_admin"
private const val KEY_DISABLED = "admin_disabled"
