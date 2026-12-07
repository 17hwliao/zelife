package com.zelife.android.data.db

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.zelife.android.data.model.*
import com.zelife.android.reminder.ExactReminderScheduler
import com.zelife.android.security.CryptoEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId

data class LifeDashboardSnapshot(
    val todos: List<TodoItem> = emptyList(),
    val accounts: List<FinanceAccount> = emptyList(),
    val transactions: List<FinanceTransaction> = emptyList(),
    val financeSummary: MonthlyFinanceSummary = MonthlyFinanceSummary(),
    val vaultEntries: List<VaultEntry> = emptyList(),
    val sleepRecords: List<SleepRecord> = emptyList(),
    val sleepSummary: SleepSummary = SleepSummary(),
    val settings: AppSettings = AppSettings()
)

class LifeRepository(
    private val appContext: Context,
    private val database: LifeButlerDatabase,
    private val crypto: CryptoEngine,
    private val settingsStore: SettingsStore
) {
    private val _snapshot = MutableStateFlow(LifeDashboardSnapshot())
    val snapshot: StateFlow<LifeDashboardSnapshot> = _snapshot.asStateFlow()

    @Volatile
    private var vaultUnlocked: Boolean = false

    suspend fun setVaultUnlocked(unlocked: Boolean) {
        vaultUnlocked = unlocked
        refreshAll()
    }

    suspend fun refreshAll() = withContext(Dispatchers.IO) {
        val settings = settingsStore.load()
        val db = database.readableDatabase
        val todos = readTodos(db)
        val accounts = readAccounts(db)
        val transactions = readTransactions(db)
        val vault = readVaultEntries(db, decryptSecrets = vaultUnlocked)
        val sleeps = readSleepRecords(db)

        val financeSummary = computeMonthlyFinance(accounts, transactions, settings.monthlyBudgetCents)
        val sleepSummary = computeSleepSummary(sleeps, settings.sleepTargetMinutes)

        _snapshot.value = LifeDashboardSnapshot(
            todos = todos,
            accounts = accounts,
            transactions = transactions,
            financeSummary = financeSummary,
            vaultEntries = vault,
            sleepRecords = sleeps,
            sleepSummary = sleepSummary,
            settings = settings
        )
    }

    // region Todos & Exact Reminders
    suspend fun addTodo(
        title: String,
        notes: String = "",
        remindAtMillis: Long? = null,
        repeatRule: RepeatRule = RepeatRule.NONE,
        priority: TodoPriority = TodoPriority.NORMAL,
        category: String = "日常"
    ): TodoItem = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val db = database.writableDatabase
        val id = db.insert(
            "todos",
            null,
            ContentValues().apply {
                put("title", title.trim())
                put("notes", notes.trim())
                if (remindAtMillis != null) {
                    put("due_at", remindAtMillis)
                    put("remind_at", remindAtMillis)
                }
                put("repeat_rule", repeatRule.name)
                put("priority", priority.name)
                put("category", category.ifBlank { "日常" })
                put("is_completed", 0)
                put("created_at", now)
            }
        )
        val created = TodoItem(
            id = id,
            title = title.trim(),
            notes = notes.trim(),
            dueAtMillis = remindAtMillis,
            remindAtMillis = remindAtMillis,
            repeatRule = repeatRule,
            priority = priority,
            category = category.ifBlank { "日常" },
            isCompleted = false,
            createdAtMillis = now
        )
        if (created.remindAtMillis != null) {
            ExactReminderScheduler.schedule(appContext, created)
        }
        refreshAll()
        created
    }

    suspend fun setTodoCompleted(todoId: Long, completed: Boolean) = withContext(Dispatchers.IO) {
        val db = database.writableDatabase
        db.update(
            "todos",
            ContentValues().apply { put("is_completed", if (completed) 1 else 0) },
            "id = ?",
            arrayOf(todoId.toString())
        )
        if (completed) {
            ExactReminderScheduler.cancel(appContext, todoId)
        } else {
            readTodoById(db, todoId)?.let { ExactReminderScheduler.schedule(appContext, it) }
        }
        refreshAll()
    }

    suspend fun rescheduleTodoReminder(todoId: Long, newRemindAtMillis: Long) = withContext(Dispatchers.IO) {
        val db = database.writableDatabase
        db.update(
            "todos",
            ContentValues().apply {
                put("remind_at", newRemindAtMillis)
                put("due_at", newRemindAtMillis)
                put("is_completed", 0)
            },
            "id = ?",
            arrayOf(todoId.toString())
        )
        readTodoById(db, todoId)?.let { ExactReminderScheduler.schedule(appContext, it) }
        refreshAll()
    }

    suspend fun deleteTodo(todoId: Long) = withContext(Dispatchers.IO) {
        ExactReminderScheduler.cancel(appContext, todoId)
        database.writableDatabase.delete("todos", "id = ?", arrayOf(todoId.toString()))
        refreshAll()
    }

    suspend fun rescheduleAllFutureReminders() = withContext(Dispatchers.IO) {
        val todos = readTodos(database.readableDatabase)
        val now = System.currentTimeMillis()
        todos.filter { !it.isCompleted && (it.remindAtMillis ?: 0L) > now }.forEach { todo ->
            ExactReminderScheduler.schedule(appContext, todo)
        }
    }
    // endregion

    // region Finance
    suspend fun addAccount(name: String, type: AccountType, initialBalanceCents: Long, accentHex: Long) =
        withContext(Dispatchers.IO) {
            database.writableDatabase.insert(
                "accounts",
                null,
                ContentValues().apply {
                    put("name", name.trim())
                    put("type", type.name)
                    put("balance_cents", initialBalanceCents)
                    put("accent_hex", accentHex)
                }
            )
            refreshAll()
        }

    suspend fun addTransaction(
        type: TransactionType,
        amountCents: Long,
        category: String,
        accountId: Long,
        toAccountId: Long? = null,
        note: String = "",
        occurredAtMillis: Long = System.currentTimeMillis()
    ) = withContext(Dispatchers.IO) {
        require(amountCents > 0L) { "Amount must be positive" }
        if (type == TransactionType.TRANSFER) {
            require(toAccountId != null && toAccountId != accountId) {
                "Transfer requires two distinct accounts"
            }
        }
        val db = database.writableDatabase
        db.beginTransaction()
        try {
            db.insert(
                "transactions",
                null,
                ContentValues().apply {
                    put("type", type.name)
                    put("amount_cents", amountCents)
                    put("category", category.ifBlank { if (type == TransactionType.INCOME) "收入" else "日常" })
                    put("account_id", accountId)
                    if (toAccountId != null) put("to_account_id", toAccountId)
                    put("note", note.trim())
                    put("occurred_at", occurredAtMillis)
                }
            )
            when (type) {
                TransactionType.EXPENSE -> adjustBalance(db, accountId, -amountCents)
                TransactionType.INCOME -> adjustBalance(db, accountId, amountCents)
                TransactionType.TRANSFER -> {
                    adjustBalance(db, accountId, -amountCents)
                    if (toAccountId != null && toAccountId != accountId) {
                        adjustBalance(db, toAccountId, amountCents)
                    }
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        refreshAll()
    }

    suspend fun addTransactionsBatch(items: List<FinanceTransaction>): Int = withContext(Dispatchers.IO) {
        if (items.isEmpty()) return@withContext 0
        val db = database.writableDatabase
        var inserted = 0
        db.beginTransaction()
        try {
            items.forEach { tx ->
                if (tx.amountCents <= 0L) return@forEach
                db.insert(
                    "transactions",
                    null,
                    ContentValues().apply {
                        put("type", tx.type.name)
                        put("amount_cents", tx.amountCents)
                        put("category", tx.category.ifBlank { if (tx.type == TransactionType.INCOME) "收入" else "日常" })
                        put("account_id", tx.accountId)
                        if (tx.toAccountId != null) put("to_account_id", tx.toAccountId)
                        put("note", tx.note.trim())
                        put("occurred_at", tx.occurredAtMillis)
                    }
                )
                when (tx.type) {
                    TransactionType.EXPENSE -> adjustBalance(db, tx.accountId, -tx.amountCents)
                    TransactionType.INCOME -> adjustBalance(db, tx.accountId, tx.amountCents)
                    TransactionType.TRANSFER -> {
                        adjustBalance(db, tx.accountId, -tx.amountCents)
                        val toId = tx.toAccountId
                        if (toId != null && toId != tx.accountId) {
                            adjustBalance(db, toId, tx.amountCents)
                        }
                    }
                }
                inserted++
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        refreshAll()
        inserted
    }

    suspend fun deleteTransaction(transactionId: Long) = withContext(Dispatchers.IO) {
        val db = database.writableDatabase
        db.beginTransaction()
        try {
            val tx = readTransactions(db).firstOrNull { it.id == transactionId }
            if (tx != null) {
                db.delete("transactions", "id = ?", arrayOf(transactionId.toString()))
                when (tx.type) {
                    TransactionType.EXPENSE -> adjustBalance(db, tx.accountId, tx.amountCents)
                    TransactionType.INCOME -> adjustBalance(db, tx.accountId, -tx.amountCents)
                    TransactionType.TRANSFER -> {
                        if (tx.toAccountId != null && tx.toAccountId != tx.accountId) {
                            adjustBalance(db, tx.accountId, tx.amountCents)
                            adjustBalance(db, tx.toAccountId, -tx.amountCents)
                        }
                    }
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        refreshAll()
    }

    private fun adjustBalance(db: SQLiteDatabase, accountId: Long, deltaCents: Long) {
        db.execSQL(
            "UPDATE accounts SET balance_cents = balance_cents + ? WHERE id = ?",
            arrayOf(deltaCents, accountId)
        )
    }
    // endregion

    // region Vault (Encrypted)
    suspend fun addVaultEntry(
        serviceName: String,
        username: String,
        passwordPlain: String,
        website: String = "",
        notes: String = "",
        category: VaultCategory = VaultCategory.COMMON
    ) = withContext(Dispatchers.IO) {
        val encPass = crypto.encrypt(passwordPlain)
        val encNotes = if (notes.isBlank()) "" else crypto.encrypt(notes.trim())
        database.writableDatabase.insert(
            "vault_entries",
            null,
            ContentValues().apply {
                put("service_name", serviceName.trim())
                put("username", username.trim())
                put("password_enc", encPass)
                put("website", website.trim())
                put("notes_enc", encNotes)
                put("category", category.name)
                put("updated_at", System.currentTimeMillis())
            }
        )
        refreshAll()
    }

    suspend fun deleteVaultEntry(entryId: Long) = withContext(Dispatchers.IO) {
        database.writableDatabase.delete("vault_entries", "id = ?", arrayOf(entryId.toString()))
        refreshAll()
    }
    // endregion

    // region Sleep
    suspend fun addSleepRecord(
        bedTimeMillis: Long,
        wakeTimeMillis: Long,
        qualityScore: Int,
        note: String = ""
    ) = withContext(Dispatchers.IO) {
        val safeWake = if (wakeTimeMillis <= bedTimeMillis) bedTimeMillis + 60_000L else wakeTimeMillis
        database.writableDatabase.insert(
            "sleep_records",
            null,
            ContentValues().apply {
                put("bed_time", bedTimeMillis)
                put("wake_time", safeWake)
                put("quality_score", qualityScore.coerceIn(1, 5))
                put("note", note.trim())
                put("created_at", System.currentTimeMillis())
            }
        )
        refreshAll()
    }

    suspend fun deleteSleepRecord(recordId: Long) = withContext(Dispatchers.IO) {
        database.writableDatabase.delete("sleep_records", "id = ?", arrayOf(recordId.toString()))
        refreshAll()
    }

    suspend fun toggleSleepTracking(
        qualityOnWake: Int = 4,
        noteOnWake: String = "一键睡眠打卡"
    ): SleepClockResult = withContext(Dispatchers.IO) {
        val current = settingsStore.load()
        val activeStart = current.activeSleepStartMillis
        if (activeStart == null) {
            settingsStore.save(current.copy(activeSleepStartMillis = System.currentTimeMillis()))
            refreshAll()
            SleepClockResult.STARTED
        } else {
            val now = System.currentTimeMillis()
            settingsStore.save(current.copy(activeSleepStartMillis = null))
            if (now - activeStart >= 60_000L) {
                addSleepRecord(activeStart, now, qualityOnWake, noteOnWake)
                SleepClockResult.RECORDED
            } else {
                refreshAll()
                SleepClockResult.TOO_SHORT_DISCARDED
            }
        }
    }
    // endregion

    // region Settings
    suspend fun updateSettings(transform: (AppSettings) -> AppSettings) = withContext(Dispatchers.IO) {
        val updated = transform(settingsStore.load())
        settingsStore.save(updated)
        refreshAll()
    }
    // endregion

    // region Readers & Calculators
    private fun readTodoById(db: SQLiteDatabase, id: Long): TodoItem? =
        readTodos(db).firstOrNull { it.id == id }

    private fun readTodos(db: SQLiteDatabase): List<TodoItem> {
        val list = mutableListOf<TodoItem>()
        db.rawQuery(
            """
            SELECT id, title, notes, due_at, remind_at, repeat_rule, priority, category, is_completed, created_at
            FROM todos
            ORDER BY is_completed ASC,
                     CASE WHEN remind_at IS NULL THEN 1 ELSE 0 END ASC,
                     remind_at ASC,
                     created_at DESC
            """.trimIndent(),
            null
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    TodoItem(
                        id = c.getLong(0),
                        title = c.getString(1),
                        notes = c.getString(2),
                        dueAtMillis = if (c.isNull(3)) null else c.getLong(3),
                        remindAtMillis = if (c.isNull(4)) null else c.getLong(4),
                        repeatRule = RepeatRule.fromName(c.getString(5)),
                        priority = TodoPriority.fromName(c.getString(6)),
                        category = c.getString(7),
                        isCompleted = c.getInt(8) == 1,
                        createdAtMillis = c.getLong(9)
                    )
                )
            }
        }
        return list
    }

    private fun readAccounts(db: SQLiteDatabase): List<FinanceAccount> {
        val list = mutableListOf<FinanceAccount>()
        db.rawQuery(
            "SELECT id, name, type, balance_cents, accent_hex FROM accounts ORDER BY id ASC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    FinanceAccount(
                        id = c.getLong(0),
                        name = c.getString(1),
                        type = AccountType.fromName(c.getString(2)),
                        balanceCents = c.getLong(3),
                        accentHex = c.getLong(4)
                    )
                )
            }
        }
        return list
    }

    private fun readTransactions(db: SQLiteDatabase): List<FinanceTransaction> {
        val list = mutableListOf<FinanceTransaction>()
        db.rawQuery(
            """
            SELECT id, type, amount_cents, category, account_id, to_account_id, note, occurred_at
            FROM transactions
            ORDER BY occurred_at DESC
            LIMIT 200
            """.trimIndent(),
            null
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    FinanceTransaction(
                        id = c.getLong(0),
                        type = TransactionType.fromName(c.getString(1)),
                        amountCents = c.getLong(2),
                        category = c.getString(3),
                        accountId = c.getLong(4),
                        toAccountId = if (c.isNull(5)) null else c.getLong(5),
                        note = c.getString(6),
                        occurredAtMillis = c.getLong(7)
                    )
                )
            }
        }
        return list
    }

    private fun readVaultEntries(db: SQLiteDatabase, decryptSecrets: Boolean): List<VaultEntry> {
        val list = mutableListOf<VaultEntry>()
        db.rawQuery(
            """
            SELECT id, service_name, username, password_enc, website, notes_enc, category, updated_at
            FROM vault_entries
            ORDER BY updated_at DESC
            """.trimIndent(),
            null
        ).use { c ->
            while (c.moveToNext()) {
                val decryptedPass = if (decryptSecrets) {
                    runCatching { crypto.decrypt(c.getString(3)) }.getOrDefault("")
                } else {
                    ""
                }
                val decryptedNotes = if (decryptSecrets) {
                    runCatching { crypto.decrypt(c.getString(5)) }.getOrDefault("")
                } else {
                    ""
                }
                list.add(
                    VaultEntry(
                        id = c.getLong(0),
                        serviceName = c.getString(1),
                        username = c.getString(2),
                        passwordPlain = decryptedPass,
                        website = c.getString(4),
                        notes = decryptedNotes,
                        category = VaultCategory.fromName(c.getString(6)),
                        updatedAtMillis = c.getLong(7)
                    )
                )
            }
        }
        return list
    }

    private fun readSleepRecords(db: SQLiteDatabase): List<SleepRecord> {
        val list = mutableListOf<SleepRecord>()
        db.rawQuery(
            """
            SELECT id, bed_time, wake_time, quality_score, note, created_at
            FROM sleep_records
            ORDER BY wake_time DESC
            LIMIT 60
            """.trimIndent(),
            null
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    SleepRecord(
                        id = c.getLong(0),
                        bedTimeMillis = c.getLong(1),
                        wakeTimeMillis = c.getLong(2),
                        qualityScore = c.getInt(3),
                        note = c.getString(4),
                        createdAtMillis = c.getLong(5)
                    )
                )
            }
        }
        return list
    }

    companion object {
        fun computeMonthlyFinance(
            accounts: List<FinanceAccount>,
            transactions: List<FinanceTransaction>,
            monthlyBudgetCents: Long,
            nowDate: LocalDate = LocalDate.now(),
            zoneId: ZoneId = ZoneId.systemDefault()
        ): MonthlyFinanceSummary {
            val monthStartMillis = nowDate.withDayOfMonth(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
            val monthTx = transactions.filter { it.occurredAtMillis >= monthStartMillis }
            val expense = monthTx.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amountCents }
            val income = monthTx.filter { it.type == TransactionType.INCOME }.sumOf { it.amountCents }
            val byCategory = monthTx
                .filter { it.type == TransactionType.EXPENSE }
                .groupBy { it.category }
                .mapValues { (_, list) -> list.sumOf { it.amountCents } }
                .entries
                .sortedByDescending { it.value }
                .map { it.key to it.value }
            val totalAssets = accounts.sumOf { it.balanceCents }

            return MonthlyFinanceSummary(
                totalAssetsCents = totalAssets,
                monthExpenseCents = expense,
                monthIncomeCents = income,
                monthlyBudgetCents = monthlyBudgetCents,
                categoryExpenseCents = byCategory
            )
        }

        fun computeSleepSummary(
            records: List<SleepRecord>,
            targetMinutes: Int
        ): SleepSummary {
            val recent = records.take(7).reversed()
            val avg = if (recent.isEmpty()) 0 else recent.map { it.durationMinutes }.average().toInt()
            val reached = recent.count { it.durationMinutes >= targetMinutes }
            return SleepSummary(
                averageMinutes = avg,
                targetMinutes = targetMinutes,
                lastRecord = records.firstOrNull(),
                recentSevenDays = recent,
                goalReachedCount = reached
            )
        }
    }
}
