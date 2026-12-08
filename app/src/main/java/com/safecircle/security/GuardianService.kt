package com.safecircle.security

import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import com.safecircle.R
import com.safecircle.coach.SmartNudges
import com.safecircle.core.Dates
import com.safecircle.core.GuardianNotifier
import com.safecircle.core.Plan
import com.safecircle.core.SettingsKeys
import com.safecircle.data.CircleRepository

/**
 * GuardianService — the always-on, on-device protection monitor.
 *
 * It never touches the network (the app has no INTERNET permission at all). Every tick
 * is a local read: Private DNS value, installed packages, VPN state, usage events.
 *
 * Each tick:
 *   1. Reads Private DNS. If it was changed away from the family resolver, raises a
 *      persistent, friendly warning and records the event for the buddy summary.
 *   2. Detects VPN/Tor/proxy apps and an active VPN interface; warns.
 *   3. Feeds the smart-nudge engine: late-night spikes and long idle time, both computed
 *      on-device from [UsageStatsManager] (no content, only timestamps).
 *   4. Re-arms the coach's pre-urge nudge if it got lost (e.g. after a reboot).
 *
 * The service is startForeground with type specialUse; the user sees a low-priority,
 * non-dismissable notification that explains exactly what is running.
 */
class GuardianService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var repo: CircleRepository
    private lateinit var dns: DnsEnforcer
    private lateinit var gate: PinGate
    private lateinit var nudges: SmartNudges
    private lateinit var bypass: BypassGuard

    private val tick = object : Runnable {
        override fun run() {
            runCatching { doTick() }
            handler.postDelayed(this, TICK_MS)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        GuardianNotifier.ensureChannels(this)
        // One process-wide gate; see PinGateProvider.
        gate = PinGateProvider.get(this)
        dns = DnsEnforcer(this, gate)
        repo = CircleRepository(this)
        nudges = SmartNudges(this)
        bypass = BypassGuard(this)
        startForegroundCompat()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        handler.removeCallbacks(tick)
        handler.post(tick)
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        super.onDestroy()
    }

    private fun doTick() {
        val resolverId = repo.settings.get(SettingsKeys.RESOLVER) ?: FamilyResolver.CLOUDFLARE_FAMILIES.id
        val resolver = FamilyResolver.fromId(resolverId)
        val state = dns.read()
        val compliant = DnsPolicy.isCompliant(state, resolver)

        val bypassStatus = bypass.status()

        // Notifications: describe the *state*, never scold.
        when {
            !compliant && state is DnsState.Hostname ->
                GuardianNotifier.showGuardian(
                    this,
                    getString(R.string.guard_dns_changed_title),
                    getString(R.string.guard_dns_changed_text, state.value),
                )
            !compliant ->
                GuardianNotifier.showGuardian(
                    this,
                    getString(R.string.guard_off_title),
                    getString(R.string.guard_off_text),
                )
            bypassStatus.level != BypassGuard.BypassStatus.Level.OK ->
                GuardianNotifier.showGuardian(
                    this,
                    getString(R.string.guard_bypass_title),
                    getString(R.string.guard_bypass_text),
                )
            else ->
                GuardianNotifier.showGuardian(
                    this,
                    getString(R.string.guard_ok_title, resolver.labelEn),
                    getString(R.string.guard_ok_text),
                )
        }

        // App blocker: if a blocked app was opened inside its quiet window, show the calm pause.
        // Debounced inside AppBlockGuard; never fires while SafeCircle itself is on screen.
        val appBlock = AppBlockGuard(this)
        if (!appBlock.isSelfInForeground()) {
            appBlock.evaluate()?.let { hit -> appBlock.showBlockedScreen(hit) }
        }

        // Smart nudges (on-device). Both are rate-limited inside SmartNudges.
        nudges.evaluate(
            usage = usageSnapshot(),
            plan = repo.plan.get().takeIf { it.whenThen.isNotBlank() } ?: Plan(),
            // The More tab switch is authoritative; a nudge the user turned off must not appear.
            allowNudge = repo.settings.getBoolean(SettingsKeys.SMART_NUDGES, true),
        )

        // Keep a compact, local log of protection state changes (no content, just events).
        repo.settings.put(SettingsKeys.LAST_GUARD_TICK, System.currentTimeMillis().toString())
        repo.settings.put(SettingsKeys.LAST_DNS_STATE, state.describe())
        repo.settings.put(SettingsKeys.LAST_VPN_STATE, if (bypassStatus.vpnActive) "vpn" else "none")
    }

    /**
     * Usage snapshot for smart nudges. Uses UsageStatsManager locally with a 24h window.
     * We deliberately store ONLY: whether there was a late-night usage spike today, and
     * the last time the user was active. No app names, no content.
     */
    private fun usageSnapshot(): SmartNudges.UsageSnapshot {
        val usm = getSystemService(UsageStatsManager::class.java) ?: return SmartNudges.UsageSnapshot(0, 0, 0)
        val now = System.currentTimeMillis()
        val since = now - 24 * 60 * 60 * 1000L
        val events: UsageEvents = usm.queryEvents(since, now)
        var lateNightMinutes = 0
        var lastEvent = 0L
        val e = UsageEvents.Event()
        var hour = 0
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            val at = e.timeStamp
            if (at > lastEvent) lastEvent = at
            hour = Dates.hourOf(at, java.time.ZoneId.systemDefault())
            if (e.eventType == UsageEvents.Event.ACTIVITY_RESUMED && (hour >= 23 || hour < 6)) {
                // Count distinct resume events in the night window as a coarse "spike" proxy.
                lateNightMinutes++
            }
        }
        return SmartNudges.UsageSnapshot(
            lateNightEvents = lateNightMinutes,
            lastActivityAtMillis = lastEvent,
            nowMillis = now,
        )
    }

    private fun startForegroundCompat() {
        val open = android.app.PendingIntent.getActivity(
            this, 0,
            Intent(this, com.safecircle.ui.MainActivity::class.java),
            android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = androidx.core.app.NotificationCompat.Builder(this, GuardianNotifier.CHANNEL_GUARD)
            .setSmallIcon(R.drawable.ic_shield)
            .setContentTitle(getString(R.string.guard_running_title))
            .setContentText(getString(R.string.guard_running_text))
            .setOngoing(true)
            .setPriority(androidx.core.app.NotificationCompat.PRIORITY_MIN)
            .setContentIntent(open)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(FG_ID, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(FG_ID, n)
        }
    }

    companion object {
        private const val TICK_MS = 60_000L
        private const val FG_ID = 42

        fun start(context: android.content.Context) {
            runCatching {
                val i = Intent(context, GuardianService::class.java)
                if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(i) else context.startService(i)
            }
        }

        fun stop(context: android.content.Context) {
            runCatching { context.stopService(Intent(context, GuardianService::class.java)) }
            GuardianNotifier.cancelGuardian(context)
        }
    }
}
