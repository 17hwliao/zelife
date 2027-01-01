package com.zelife.android.data.db

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.zelife.android.data.model.AccountType
import com.zelife.android.data.model.FinanceAccount

class LifeButlerDatabase(context: Context) : SQLiteOpenHelper(
    context,
    DB_NAME,
    null,
    DB_VERSION
) {
    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE todos (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL,
                notes TEXT NOT NULL DEFAULT '',
                due_at INTEGER,
                remind_at INTEGER,
                repeat_rule TEXT NOT NULL DEFAULT 'NONE',
                priority TEXT NOT NULL DEFAULT 'NORMAL',
                category TEXT NOT NULL DEFAULT '日常',
                is_completed INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_todos_remind ON todos(is_completed, remind_at)")

        db.execSQL(
            """
            CREATE TABLE accounts (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                type TEXT NOT NULL,
                balance_cents INTEGER NOT NULL DEFAULT 0,
                accent_hex INTEGER NOT NULL
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE transactions (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                type TEXT NOT NULL,
                amount_cents INTEGER NOT NULL,
                category TEXT NOT NULL,
                account_id INTEGER NOT NULL,
                to_account_id INTEGER,
                note TEXT NOT NULL DEFAULT '',
                occurred_at INTEGER NOT NULL,
                FOREIGN KEY(account_id) REFERENCES accounts(id) ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_tx_time ON transactions(occurred_at DESC)")

        db.execSQL(
            """
            CREATE TABLE vault_entries (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                service_name TEXT NOT NULL,
                username TEXT NOT NULL,
                password_enc TEXT NOT NULL,
                website TEXT NOT NULL DEFAULT '',
                notes_enc TEXT NOT NULL DEFAULT '',
                category TEXT NOT NULL DEFAULT 'COMMON',
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_vault_cat ON vault_entries(category, updated_at DESC)")

        db.execSQL(
            """
            CREATE TABLE sleep_records (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                bed_time INTEGER NOT NULL,
                wake_time INTEGER NOT NULL,
                quality_score INTEGER NOT NULL DEFAULT 4,
                note TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_sleep_wake ON sleep_records(wake_time DESC)")

        createV2Tables(db)
        seedInitialData(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) createV2Tables(db)
    }

    private fun createV2Tables(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS custom_trackers (
                id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL COLLATE NOCASE UNIQUE,
                description TEXT NOT NULL, mode TEXT NOT NULL, unit TEXT NOT NULL,
                accent_hex INTEGER NOT NULL, target_per_week INTEGER, voice_keywords TEXT NOT NULL,
                allow_agent_analysis INTEGER NOT NULL, created_at INTEGER NOT NULL
            )
        """)
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS custom_tracker_entries (
                id INTEGER PRIMARY KEY AUTOINCREMENT, tracker_id INTEGER NOT NULL,
                occurred_date TEXT NOT NULL, occurred_at INTEGER NOT NULL,
                count INTEGER NOT NULL CHECK(count >= 1), numeric_value REAL, note TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                FOREIGN KEY(tracker_id) REFERENCES custom_trackers(id) ON DELETE CASCADE
            )
        """)
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_tracker_date ON custom_tracker_entries(tracker_id, occurred_date)")
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS agent_analysis_history (
                id INTEGER PRIMARY KEY AUTOINCREMENT, scope TEXT NOT NULL, target_id INTEGER,
                title TEXT NOT NULL, payload_json TEXT NOT NULL, report_markdown TEXT NOT NULL,
                source_engine TEXT NOT NULL, created_at INTEGER NOT NULL
            )
        """)
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_analysis_scope ON agent_analysis_history(scope, target_id, created_at DESC)")
    }

    private fun seedInitialData(db: SQLiteDatabase) {
        // Only seed zero-balance starter accounts so first-run accounting and voice entry work immediately
        // without injecting any mock balances, todos, transactions, sleep records, or private trackers.
        DEFAULT_SEED_ACCOUNTS.forEach { account ->
            db.insertOrThrow(
                "accounts",
                null,
                ContentValues().apply {
                    put("name", account.name)
                    put("type", account.type.name)
                    put("balance_cents", account.balanceCents)
                    put("accent_hex", account.accentHex)
                }
            )
        }
    }

    companion object {
        const val DB_NAME = "zelife_local.db"
        const val DB_VERSION = 2

        val DEFAULT_SEED_ACCOUNTS: List<FinanceAccount> = listOf(
            FinanceAccount(name = "微信零钱", type = AccountType.WECHAT, balanceCents = 0L, accentHex = 0xFF15803DL),
            FinanceAccount(name = "支付宝", type = AccountType.ALIPAY, balanceCents = 0L, accentHex = 0xFF1D4ED8L),
            FinanceAccount(name = "储蓄卡", type = AccountType.BANK, balanceCents = 0L, accentHex = 0xFF4F46E5L),
            FinanceAccount(name = "现金", type = AccountType.CASH, balanceCents = 0L, accentHex = 0xFFD97706L)
        )
    }
}
