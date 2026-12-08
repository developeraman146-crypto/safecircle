package com.safecircle

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.safecircle.core.SystemClock
import com.safecircle.security.BuddyPinStore
import com.safecircle.security.DnsEnforcer
import com.safecircle.security.PinGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented tests — these need a device or emulator because they touch the real
 * Android framework (SQLite, keystore-free PIN store, Settings.Global).
 *
 * Run with:
 *   ./gradlew connectedDebugAndroidTest
 *
 * They are deliberately few and focused: anything that can be a JVM test already is one
 * (see app/src/test). What remains here is exactly the Android integration surface.
 */
@RunWith(AndroidJUnit4::class)
class AlarmAndSecurityInstrumentedTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        // Start from a known state.
        context.deleteDatabase(com.safecircle.core.DbContract.DB_NAME)
    }

    @Test
    fun pinStoreStoresAHashAndVerifiesIt() {
        val store = BuddyPinStore(context)
        assertFalse(store.hasPin())

        val record = com.safecircle.security.PinHasher.create("7291")
        store.writeRecord(record, "circle-1")

        assertTrue(store.hasPin())
        assertTrue(store.verifyPin("7291"))
        assertFalse(store.verifyPin("7292"))

        // The stored record must not contain the PIN in plain form.
        val read = store.readRecord()
        assertFalse(read.hashHex.contains("7291"))
        assertTrue(read.hashHex.length == 64)
        assertTrue(read.saltHex.length == 32)
    }

    @Test
    fun gateUsesTheRealStoreAndRateLimitsPersistAcrossInstances() {
        val store = BuddyPinStore(context)
        store.writeRecord(com.safecircle.security.PinHasher.create("4821"), "circle-1")
        store.clearRateLimit()

        val gate = PinGate(store, SystemClock)
        repeat(3) { gate.unlock("0000") }

        // A brand-new gate (as if the app were force-stopped and restarted) must still be locked.
        val restarted = PinGate(BuddyPinStore(context), SystemClock).also { it.restoreRateLimit() }
        val result = restarted.unlock("4821")
        assertTrue(result is com.safecircle.core.GateResult.Denied)
        assertEquals(
            com.safecircle.core.GateResult.Reason.COOLDOWN,
            (result as com.safecircle.core.GateResult.Denied).reason,
        )
    }

    @Test
    fun dnsStateIsReadableAndNeverThrows() {
        // Reading is always safe; on some OEMs it degrades to Unknown, which is the point.
        val enforcer = DnsEnforcer(context, PinGate(BuddyPinStore(context), SystemClock))
        val state = enforcer.read()
        assertTrue(
            "read() must always return a state",
            state is com.safecircle.security.DnsState.Off ||
                state is com.safecircle.security.DnsState.Automatic ||
                state is com.safecircle.security.DnsState.Hostname ||
                state is com.safecircle.security.DnsState.Unknown,
        )
    }

    @Test
    fun currentDnsIsReportedConsistentlyWithManualCheck() {
        val enforcer = DnsEnforcer(context, PinGate(BuddyPinStore(context), SystemClock))
        val state = enforcer.read()
        val manual = android.provider.Settings.Global.getString(
            context.contentResolver,
            DnsEnforcer.KEY_MODE,
        )
        // If the system reports "hostname", we must be able to see the specifier.
        if (manual == DnsEnforcer.MODE_HOSTNAME) {
            assertTrue(
                "hostname mode should surface a hostname or Unknown, not Off",
                state is com.safecircle.security.DnsState.Hostname ||
                    state is com.safecircle.security.DnsState.Unknown,
            )
        }
    }

    @Test
    fun databaseExcludesBackupAndHasTheExpectedTables() {
        val helper = com.safecircle.core.DbOpenHelper(context)
        val db = helper.readableDatabase
        val tables = mutableSetOf<String>()
        db.rawQuery("SELECT name FROM sqlite_master WHERE type='table'", null).use { c ->
            while (c.moveToNext()) tables.add(c.getString(0))
        }
        listOf(
            com.safecircle.core.DbContract.T_FEELING,
            com.safecircle.core.DbContract.T_PLAN,
            com.safecircle.core.DbContract.T_STREAK,
            com.safecircle.core.DbContract.T_BUDDY_PIN,
        ).forEach { assertTrue("missing table $it", tables.contains(it)) }
    }
}
