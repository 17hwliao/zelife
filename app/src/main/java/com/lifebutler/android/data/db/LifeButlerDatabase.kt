package com.lifebutler.android.data.db

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.lifebutler.android.data.model.AccountType
import com.lifebutler.android.data.model.RepeatRule
import com.lifebutler.android.data.model.TodoPriority
import com.lifebutler.android.data.model.TransactionType
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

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

        seedInitialData(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Reserved for future schema migrations
    }

    private fun seedInitialData(db: SQLiteDatabase) {
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)

        val wechatId = db.insert(
            "accounts",
            null,
            ContentValues().apply {
                put("name", "微信零钱")
                put("type", AccountType.WECHAT.name)
                put("balance_cents", 286000L)
                put("accent_hex", 0xFF34A853L)
            }
        )
        val alipayId = db.insert(
            "accounts",
            null,
            ContentValues().apply {
                put("name", "支付宝")
                put("type", AccountType.ALIPAY.name)
                put("balance_cents", 542000L)
                put("accent_hex", 0xFF007AFFL)
            }
        )
        db.insert(
            "accounts",
            null,
            ContentValues().apply {
                put("name", "工资储蓄卡")
                put("type", AccountType.BANK.name)
                put("balance_cents", 2480000L)
                put("accent_hex", 0xFF5856D6L)
            }
        )
        db.insert(
            "accounts",
            null,
            ContentValues().apply {
                put("name", "日常现金")
                put("type", AccountType.CASH.name)
                put("balance_cents", 60000L)
                put("accent_hex", 0xFFFF9500L)
            }
        )

        val tonight20 = today.atTime(LocalTime.of(20, 0)).atZone(zone).toInstant().toEpochMilli()
        val tomorrow9 = today.plusDays(1).atTime(LocalTime.of(9, 30)).atZone(zone).toInstant().toEpochMilli()

        db.insert(
            "todos",
            null,
            ContentValues().apply {
                put("title", "整理本周支出与月度预算")
                put("notes", "核对餐饮和日常开销，看看预算余量")
                put("due_at", tonight20)
                put("remind_at", if (tonight20 > now) tonight20 else tomorrow9)
                put("repeat_rule", RepeatRule.WEEKLY.name)
                put("priority", TodoPriority.HIGH.name)
                put("category", "财务")
                put("is_completed", 0)
                put("created_at", now)
            }
        )
        db.insert(
            "todos",
            null,
            ContentValues().apply {
                put("title", "晚上 23:00 准备入睡")
                put("notes", "放下手机，保持 7.5 小时规律作息")
                put("due_at", tomorrow9)
                put("remind_at", tomorrow9)
                put("repeat_rule", RepeatRule.DAILY.name)
                put("priority", TodoPriority.NORMAL.name)
                put("category", "健康")
                put("is_completed", 0)
                put("created_at", now - 60_000L)
            }
        )

        db.insert(
            "transactions",
            null,
            ContentValues().apply {
                put("type", TransactionType.EXPENSE.name)
                put("amount_cents", 3600L)
                put("category", "餐饮")
                put("account_id", alipayId)
                put("note", "轻食午餐 + 拿铁")
                put("occurred_at", now - 3 * 3600_000L)
            }
        )
        db.insert(
            "transactions",
            null,
            ContentValues().apply {
                put("type", TransactionType.EXPENSE.name)
                put("amount_cents", 1400L)
                put("category", "交通")
                put("account_id", wechatId)
                put("note", "地铁通勤")
                put("occurred_at", now - 26 * 3600_000L)
            }
        )

        // Seed recent 3 nights sleep records so the Apple Health chart looks informative out of the box
        val sampleDurations = listOf(
            Triple(3L, 23 to 20, 7 to 10),
            Triple(2L, 23 to 45, 7 to 0),
            Triple(1L, 23 to 10, 7 to 5)
        )
        sampleDurations.forEachIndexed { idx, (daysAgo, bedHm, wakeHm) ->
            val wakeDate = today.minusDays(daysAgo - 1)
            val bedDate = wakeDate.minusDays(1)
            val bedMs = bedDate.atTime(bedHm.first, bedHm.second).atZone(zone).toInstant().toEpochMilli()
            val wakeMs = wakeDate.atTime(wakeHm.first, wakeHm.second).atZone(zone).toInstant().toEpochMilli()
            db.insert(
                "sleep_records",
                null,
                ContentValues().apply {
                    put("bed_time", bedMs)
                    put("wake_time", wakeMs)
                    put("quality_score", if (idx == 1) 3 else 4)
                    put("note", if (idx == 2) "睡眠平稳，醒来精神不错" else "规律作息")
                    put("created_at", wakeMs)
                }
            )
        }
    }

    companion object {
        const val DB_NAME = "lifebutler_local.db"
        const val DB_VERSION = 1
    }
}
