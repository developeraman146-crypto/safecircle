package com.safecircle.core

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * The one database for all on-device state.
 *
 * Kept deliberately small and explicit: an auditor can read this file top-to-bottom and
 * see every column this app ever stores. No ORM, no generated code, no hidden schemas.
 *
 * See [DbContract] for what is stored and what is never stored.
 */
/**
 * Non-closing accessors. The helper owns one connection pair; callers must NOT close
 * the database they receive (closing would break every later caller).
 */
fun <T> DbOpenHelper.rw(block: (SQLiteDatabase) -> T): T = block(writableDatabase)
fun <T> DbOpenHelper.ro(block: (SQLiteDatabase) -> T): T = block(readableDatabase)

class DbOpenHelper(context: Context) : SQLiteOpenHelper(
    context.applicationContext,
    DbContract.DB_NAME,
    null,
    DbContract.DB_VERSION,
) {
    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        // Foreign keys on; writes are serialised so the guardian service and UI never race.
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE ${DbContract.T_FEELING} (
              id INTEGER PRIMARY KEY AUTOINCREMENT,
              created_at INTEGER NOT NULL,
              feeling TEXT NOT NULL,
              action TEXT,
              outcome TEXT NOT NULL,
              note TEXT
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX idx_feeling_created ON ${DbContract.T_FEELING}(created_at)")

        db.execSQL(
            """
            CREATE TABLE ${DbContract.T_EXERCISE} (
              day TEXT PRIMARY KEY,
              exercise_id TEXT NOT NULL,
              done_at INTEGER NOT NULL
            )
            """.trimIndent(),
        )

        db.execSQL(
            """
            CREATE TABLE ${DbContract.T_PLAN} (
              id INTEGER PRIMARY KEY CHECK (id = 1),
              when_then TEXT NOT NULL,
              values_text TEXT NOT NULL,
              call_buddy_enabled INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL("INSERT INTO ${DbContract.T_PLAN}(id, when_then, values_text, call_buddy_enabled) VALUES(1, 'cold_water', '', 1)")
        createReceivedStreak(db)

        db.execSQL(
            """
            CREATE TABLE ${DbContract.T_ENCOURAGE} (
              id INTEGER PRIMARY KEY AUTOINCREMENT,
              from_member TEXT NOT NULL,
              to_member TEXT NOT NULL,
              text TEXT NOT NULL,
              created_at INTEGER NOT NULL,
              seen INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent(),
        )

        db.execSQL(
            """
            CREATE TABLE ${DbContract.T_SETTINGS} (
              key TEXT PRIMARY KEY,
              value TEXT NOT NULL
            )
            """.trimIndent(),
        )

        // Streaks are per member so the circle can show "7-day streak" for each buddy.
        db.execSQL(
            """
            CREATE TABLE ${DbContract.T_STREAK} (
              member_id TEXT PRIMARY KEY,
              current INTEGER NOT NULL DEFAULT 0,
              best INTEGER NOT NULL DEFAULT 0,
              last_delay_day TEXT,
              updated_at INTEGER NOT NULL
            )
            """.trimIndent(),
        )

        db.execSQL(
            """
            CREATE TABLE ${DbContract.T_MEMBER} (
              member_id TEXT PRIMARY KEY,
              display_name TEXT NOT NULL,
              circle_id TEXT NOT NULL,
              is_self INTEGER NOT NULL DEFAULT 0,
              joined_at INTEGER NOT NULL
            )
            """.trimIndent(),
        )

        // buddy_pin: algorithm params + salt + hash. There is no plaintext column, ever.
        db.execSQL(
            """
            CREATE TABLE ${DbContract.T_BUDDY_PIN} (
              circle_id TEXT PRIMARY KEY,
              algo TEXT NOT NULL,
              iterations INTEGER NOT NULL,
              salt_hex TEXT NOT NULL,
              hash_hex TEXT NOT NULL,
              created_at INTEGER NOT NULL
            )
            """.trimIndent(),
        )

        db.execSQL(
            """
            CREATE TABLE ${DbContract.T_BLOCKED_APP} (
              package TEXT PRIMARY KEY,
              label TEXT NOT NULL,
              start_min INTEGER NOT NULL,
              end_min INTEGER NOT NULL,
              enabled INTEGER NOT NULL DEFAULT 1
            )
            """.trimIndent(),
        )

        db.execSQL(
            """
            CREATE TABLE ${DbContract.T_BLOCKED_DOMAIN} (
              domain TEXT PRIMARY KEY,
              added_at INTEGER NOT NULL
            )
            """.trimIndent(),
        )

        // The coach's learning ledger. Everything here is derived from the user's urges,
        // which are already on-device. Nothing is uploaded (the app has no INTERNET permission).
        db.execSQL(
            """
            CREATE TABLE ${DbContract.T_COACH_EVENT} (
              id INTEGER PRIMARY KEY AUTOINCREMENT,
              created_at INTEGER NOT NULL,
              kind TEXT NOT NULL,
              payload TEXT NOT NULL
            )
            """.trimIndent(),
        )

        db.execSQL(
            """
            CREATE TABLE ${DbContract.T_NUDGE} (
              key TEXT PRIMARY KEY,
              value TEXT NOT NULL
            )
            """.trimIndent(),
        )
    }

    /**
     * A buddy's shared streak, as received by an explicit QR handoff.
     *
     * This table exists so that "the buddy sees only a streak" is true across two phones with
     * no server. It holds exactly three things: who shared, the integer they shared, and the
     * day it was true. There is no column that could hold an urge, a note, a site, or a plan.
     */
    private fun createReceivedStreak(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS ${DbContract.T_RECEIVED_STREAK} (
              member_id TEXT PRIMARY KEY,
              circle_id TEXT NOT NULL,
              streak INTEGER NOT NULL,
              shared_day TEXT NOT NULL,
              received_at INTEGER NOT NULL
            )
            """.trimIndent(),
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Migrations are explicit and additive. Never drop user data: this database is the
        // only copy of someone's private log.
        if (oldVersion < 2) {
            // v2 adds the received-streak handoff table. Additive; no backfill needed.
            createReceivedStreak(db)
        }
    }
}
