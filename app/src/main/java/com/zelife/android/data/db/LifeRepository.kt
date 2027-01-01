package com.zelife.android.data.db

import com.zelife.android.analytics.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.zelife.android.data.model.*
import com.zelife.android.reminder.ExactReminderScheduler
import com.zelife.android.security.CryptoEngine
import com.zelife.android.voice.*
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
    val settings: AppSettings = AppSettings(),
    val customTrackers: List<CustomTracker> = emptyList(),
    val customTrackerEntries: List<CustomTrackerEntry> = emptyList(),
    val financeAnalytics: FinanceAnalyticsReport = FinanceAnalyticsEngine.analyze(transactions, settings.monthlyBudgetCents),
    val sleepAnalytics: SleepAnalyticsReport = SleepAnalyticsEngine.analyze(sleepRecords, settings.sleepSchedule),
    val trackerAnalyticsMap: Map<Long, CustomTrackerAnalyticsReport> = emptyMap(),
    val analysisHistory: List<AgentAnalysisRecord> = emptyList()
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

    private val refreshMutex = Mutex()
    private val settingsMutex = Mutex()

    suspend fun refreshAll() = withContext(Dispatchers.IO) {
        refreshMutex.withLock { refreshSnapshot() }
    }

    private fun refreshSnapshot() {
        val settings = settingsStore.load()
        val db = database.readableDatabase
        val todos = readTodos(db)
        val accounts = readAccounts(db)
        val transactions = readTransactions(db)
        val vault = readVaultEntries(db, decryptSecrets = vaultUnlocked)
        val sleeps = readSleepRecords(db)
        val trackers = readCustomTrackers(db)
        val entries = readCustomTrackerEntries(db)
        val grouped = entries.groupBy { it.trackerId }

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
            customTrackers = trackers,
            customTrackerEntries = entries,
            trackerAnalyticsMap = trackers.associate { it.id to CustomTrackerAnalyticsEngine.analyze(it, grouped[it.id].orEmpty()) },
            analysisHistory = readAgentAnalysisRecords(db),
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
        val id = db.insertOrThrow(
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
        scheduleBedtimeReminder()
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
            database.writableDatabase.insertOrThrow(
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
        addTransactionsBatch(listOf(FinanceTransaction(type = type, amountCents = amountCents,
            category = category, accountId = accountId, toAccountId = toAccountId, note = note,
            occurredAtMillis = occurredAtMillis)))
        Unit
    }

    private suspend fun <T> writeBatch(block: (SQLiteDatabase) -> T): T = withContext(Dispatchers.IO) {
        val db = database.writableDatabase
        db.beginTransaction()
        val result = try {
            block(db).also { db.setTransactionSuccessful() }
        } finally {
            db.endTransaction()
        }
        refreshAll()
        result
    }

    private fun FinanceTransaction.values(): ContentValues {
        require(amountCents > 0)
        val transfer = type == TransactionType.TRANSFER
        if (transfer) require(toAccountId != null && toAccountId != accountId)
        return ContentValues().apply {
            put("type", type.name)
            put("amount_cents", amountCents)
            put("category", category.ifBlank { if (type == TransactionType.INCOME) "收入" else "日常" })
            put("account_id", accountId)
            put("to_account_id", toAccountId.takeIf { transfer })
            put("note", note.trim())
            put("occurred_at", occurredAtMillis)
        }
    }

    private fun FinanceTransaction.applyBalance(db: SQLiteDatabase, direction: Int) {
        val amount = direction * amountCents
        adjustBalance(db, accountId, if (type == TransactionType.INCOME) amount else -amount)
        if (type == TransactionType.TRANSFER) adjustBalance(db, requireNotNull(toAccountId), amount)
    }

    suspend fun addTransactionsBatch(items: List<FinanceTransaction>): Int = writeBatch { db ->
        items.forEach { tx ->
            db.insertOrThrow("transactions", null, tx.values())
            tx.applyBalance(db, 1)
        }
        items.size
    }

    suspend fun updateTransaction(tx: FinanceTransaction) = writeBatch { db ->
        updateTransaction(db, tx)
    }

    private fun updateTransaction(db: SQLiteDatabase, tx: FinanceTransaction) {
        readTransactions(db, tx.id).single().applyBalance(db, -1)
        db.replaceRow("transactions", tx.id, tx.values())
        tx.applyBalance(db, 1)
    }

    suspend fun deleteTransaction(transactionId: Long) = writeBatch { db ->
        val tx = readTransactions(db, transactionId).single()
        tx.applyBalance(db, -1)
        db.delete("transactions", "id = ?", arrayOf(transactionId.toString()))
        Unit
    }

    suspend fun deleteAccount(id: Long) = writeBatch { db ->
        deleteAccount(db, id)
    }

    private fun deleteAccount(db: SQLiteDatabase, id: Long) {
        db.rawQuery("SELECT 1 FROM transactions WHERE account_id=? OR to_account_id=? LIMIT 1",
            arrayOf(id.toString(), id.toString())).use { require(!it.moveToFirst()) { "请先处理关联流水" } }
        check(db.delete("accounts", "id=?", arrayOf(id.toString())) == 1)
    }

    private fun adjustBalance(db: SQLiteDatabase, accountId: Long, deltaCents: Long) {
        db.compileStatement("UPDATE accounts SET balance_cents = balance_cents + ? WHERE id = ?").use {
            it.bindLong(1, deltaCents)
            it.bindLong(2, accountId)
            check(it.executeUpdateDelete() == 1) { "账户不存在" }
        }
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
        database.writableDatabase.insertOrThrow(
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
        database.writableDatabase.insertOrThrow(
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
        settingsMutex.withLock { toggleSleep(qualityOnWake, noteOnWake) }
    }

    private suspend fun toggleSleep(qualityOnWake: Int, noteOnWake: String): SleepClockResult {
        val current = settingsStore.load()
        val activeStart = current.activeSleepStartMillis
        return if (activeStart == null) {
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
        settingsMutex.withLock {
            val old = settingsStore.load()
            val updated = transform(old)
            require(updated.sleepBedtimeGoalMinutes in 0..1439 && updated.sleepWakeGoalMinutes in 0..1439)
            require(updated.sleepTargetMinutes in 1..1440 && updated.buttonSoundVolume in 0f..1f)
            settingsStore.save(updated)
            if (old.sleepBedtimeReminderEnabled != updated.sleepBedtimeReminderEnabled ||
                old.sleepBedtimeGoalMinutes != updated.sleepBedtimeGoalMinutes) scheduleBedtimeReminder()
            refreshAll()
        }
    }

    fun scheduleBedtimeReminder() {
        val settings = settingsStore.load()
        val id = ExactReminderScheduler.SLEEP_REMINDER_ID
        ExactReminderScheduler.cancel(appContext, id)
        if (!settings.sleepBedtimeReminderEnabled) return
        val now = java.time.ZonedDateTime.now()
        val time = java.time.LocalTime.ofSecondOfDay(settings.sleepBedtimeGoalMinutes * 60L)
        val date = if (now.toLocalTime() < time) now.toLocalDate() else now.toLocalDate().plusDays(1)
        val next = date.atTime(time).atZone(now.zone).toInstant().toEpochMilli()
        ExactReminderScheduler.schedule(appContext, TodoItem(id, "准备入睡", remindAtMillis = next, repeatRule = RepeatRule.DAILY))
    }
    // endregion

    private fun SQLiteDatabase.replaceRow(table: String, id: Long, values: ContentValues) {
        check(update(table, values, "id=?", arrayOf(id.toString())) == 1) { "记录已变更或删除" }
    }

    suspend fun updateTodo(todo: TodoItem) = withContext(Dispatchers.IO) {
        updateTodo(database.writableDatabase, todo)
        syncReminder(todo)
        refreshAll()
    }

    private fun updateTodo(db: SQLiteDatabase, todo: TodoItem) {
        require(todo.title.isNotBlank())
        db.replaceRow("todos", todo.id, ContentValues().apply {
            put("title", todo.title.trim())
            put("notes", todo.notes)
            put("due_at", todo.dueAtMillis)
            put("remind_at", todo.remindAtMillis)
            put("repeat_rule", todo.repeatRule.name)
            put("priority", todo.priority.name)
            put("category", todo.category)
            put("is_completed", todo.isCompleted)
        })
    }

    private fun syncReminder(todo: TodoItem) {
        ExactReminderScheduler.cancel(appContext, todo.id)
        if (todo.hasFutureReminder()) ExactReminderScheduler.schedule(appContext, todo)
    }

    suspend fun updateAccount(account: FinanceAccount) = writeBatch { db ->
        updateAccount(db, account)
    }

    private fun updateAccount(db: SQLiteDatabase, account: FinanceAccount) {
        require(account.name.isNotBlank())
        db.replaceRow("accounts", account.id, ContentValues().apply {
            put("name", account.name.trim())
            put("type", account.type.name)
            put("balance_cents", account.balanceCents)
            put("accent_hex", account.accentHex)
        })
    }

    suspend fun updateSleepRecord(record: SleepRecord) = writeBatch { db ->
        updateSleepRecord(db, record)
    }

    private fun updateSleepRecord(db: SQLiteDatabase, record: SleepRecord) {
        require(record.wakeTimeMillis > record.bedTimeMillis) { "起床时间必须晚于入睡时间" }
        db.replaceRow("sleep_records", record.id, ContentValues().apply {
            put("bed_time", record.bedTimeMillis)
            put("wake_time", record.wakeTimeMillis)
            put("quality_score", record.qualityScore.coerceIn(1, 5))
            put("note", record.note)
        })
    }

    suspend fun updateVaultEntry(entry: VaultEntry) = writeBatch { db ->
        updateVaultEntry(db, entry)
    }

    private fun updateVaultEntry(db: SQLiteDatabase, entry: VaultEntry) {
        check(vaultUnlocked) { VoiceRecordCrudEngine.LOCKED }
        require(entry.passwordPlain.isNotBlank() && entry.serviceName.isNotBlank())
        db.replaceRow("vault_entries", entry.id, ContentValues().apply {
            put("service_name", entry.serviceName.trim())
            put("username", entry.username)
            put("website", entry.website)
            put("category", entry.category.name)
            put("password_enc", crypto.encrypt(entry.passwordPlain))
            put("notes_enc", if (entry.notes.isBlank()) "" else crypto.encrypt(entry.notes))
            put("updated_at", System.currentTimeMillis())
        })
    }

    private fun CustomTracker.values(): ContentValues {
        require(name.isNotBlank() && unit.isNotBlank() && (targetPerWeek == null || targetPerWeek > 0))
        return ContentValues().apply {
            put("name", name.trim())
            put("description", description)
            put("mode", mode.name)
            put("unit", unit)
            put("accent_hex", accentHex)
            put("target_per_week", targetPerWeek)
            put("voice_keywords", voiceKeywords)
            put("allow_agent_analysis", allowAgentAnalysis)
            put("created_at", createdAtMillis)
        }
    }

    suspend fun addCustomTracker(item: CustomTracker) = writeBatch { db ->
        db.insertOrThrow("custom_trackers", null, item.values())
    }

    suspend fun updateCustomTracker(item: CustomTracker) = writeBatch { db ->
        db.replaceRow("custom_trackers", item.id, item.values())
    }

    suspend fun deleteCustomTracker(id: Long) = writeBatch { db ->
        check(db.delete("custom_trackers", "id=?", arrayOf(id.toString())) == 1)
    }

    private fun readCustomTrackers(db: SQLiteDatabase): List<CustomTracker> = buildList {
        db.rawQuery("""
            SELECT id, name, description, mode, unit, accent_hex, target_per_week, voice_keywords, allow_agent_analysis, created_at
            FROM custom_trackers ORDER BY id
        """, null).use { c ->
            while (c.moveToNext()) add(
                CustomTracker(
                    id = c.getLong(0),
                    name = c.getString(1),
                    description = c.getString(2),
                    mode = TrackerMode.fromName(c.getString(3)),
                    unit = c.getString(4),
                    accentHex = c.getLong(5),
                    targetPerWeek = if (c.isNull(6)) null else c.getInt(6),
                    voiceKeywords = c.getString(7),
                    allowAgentAnalysis = c.getInt(8) == 1,
                    createdAtMillis = c.getLong(9)
                )
            )
        }
    }

    private fun CustomTrackerEntry.values(): ContentValues {
        LocalDate.parse(occurredDate)
        require(count > 0 && numericValue?.isFinite() != false)
        return ContentValues().apply {
            put("tracker_id", trackerId)
            put("occurred_date", occurredDate)
            put("occurred_at", occurredAtMillis)
            put("count", count)
            put("numeric_value", numericValue)
            put("note", note)
            put("created_at", createdAtMillis)
        }
    }

    suspend fun addCustomTrackerEntry(item: CustomTrackerEntry) = writeBatch { db ->
        db.insertOrThrow("custom_tracker_entries", null, item.values())
    }

    suspend fun updateCustomTrackerEntry(item: CustomTrackerEntry) = writeBatch { db ->
        db.replaceRow("custom_tracker_entries", item.id, item.values())
    }

    suspend fun deleteCustomTrackerEntry(id: Long) = writeBatch { db ->
        check(db.delete("custom_tracker_entries", "id=?", arrayOf(id.toString())) == 1)
    }

    private fun readCustomTrackerEntries(db: SQLiteDatabase): List<CustomTrackerEntry> = buildList {
        db.rawQuery("""
            SELECT id, tracker_id, occurred_date, occurred_at, count, numeric_value, note, created_at
            FROM custom_tracker_entries ORDER BY occurred_date DESC, id DESC
        """, null).use { c ->
            while (c.moveToNext()) add(
                CustomTrackerEntry(
                    id = c.getLong(0),
                    trackerId = c.getLong(1),
                    occurredDate = c.getString(2),
                    occurredAtMillis = c.getLong(3),
                    count = c.getInt(4),
                    numericValue = if (c.isNull(5)) null else c.getDouble(5),
                    note = c.getString(6),
                    createdAtMillis = c.getLong(7)
                )
            )
        }
    }

    // Read the addressed module from SQLite. Dashboard pagination must not truncate voice operations.
    private fun voiceSnapshot(db: SQLiteDatabase, request: ParsedVoiceIntent.ManageRecord): LifeDashboardSnapshot {
        val base = snapshot.value
        return when (request.module) {
            VoiceNavTarget.TODO -> base.copy(todos = readTodos(db))
            VoiceNavTarget.SLEEP -> base.copy(sleepRecords = readSleepRecords(db))
            VoiceNavTarget.TRACKERS -> base.copy(customTrackers = readCustomTrackers(db),
                customTrackerEntries = readCustomTrackerEntries(db))
            VoiceNavTarget.VAULT -> base.copy(vaultEntries = readVaultEntries(db,
                decryptSecrets = vaultUnlocked && request.operation == RecordOperation.EDIT))
            VoiceNavTarget.FINANCE -> base.copy(accounts = readAccounts(db),
                transactions = if (request.subTarget == RecordSubTarget.ACCOUNT) emptyList()
                    else readTransactions(db, fullHistory = true))
            else -> base
        }
    }

    suspend fun previewVoiceRecord(request: ParsedVoiceIntent.ManageRecord) = withContext(Dispatchers.IO) {
        VoiceRecordCrudEngine.accessError(request, vaultUnlocked)?.let {
            return@withContext VoiceCrudPlan(request, it, error = true)
        }
        VoiceRecordCrudEngine.plan(request, voiceSnapshot(database.readableDatabase, request), vaultUnlocked)
    }

    suspend fun applyVoiceRecord(request: ParsedVoiceIntent.ManageRecord): VoiceCrudPlan {
        if (request.operation == RecordOperation.SEARCH) return previewVoiceRecord(request)
        if (request.isDestructive && request.previewIds == null)
            return VoiceCrudPlan(request, "请先确认删除目标", error = true)
        val plan = writeBatch { db ->
            VoiceRecordCrudEngine.accessError(request, vaultUnlocked)?.let {
                return@writeBatch VoiceCrudPlan(request, it, error = true)
            }
            val data = voiceSnapshot(db, request)
            val plan = VoiceRecordCrudEngine.plan(request, data, vaultUnlocked)
            if (plan.error) return@writeBatch plan
            if (request.isDestructive) {
                val transactions = if (request.module == VoiceNavTarget.FINANCE &&
                    request.subTarget != RecordSubTarget.ACCOUNT) data.transactions.associateBy { it.id } else emptyMap()
                for (id in plan.ids) {
                    val table = when (request.module) {
                        VoiceNavTarget.TODO -> "todos"
                        VoiceNavTarget.SLEEP -> "sleep_records"
                        VoiceNavTarget.VAULT -> "vault_entries"
                        VoiceNavTarget.TRACKERS -> if (request.subTarget == RecordSubTarget.TRACKER_TABLE)
                            "custom_trackers" else "custom_tracker_entries"
                        VoiceNavTarget.FINANCE -> {
                            if (request.subTarget == RecordSubTarget.ACCOUNT) {
                                deleteAccount(db, id)
                                continue
                            }
                            transactions.getValue(id).applyBalance(db, -1)
                            "transactions"
                        }
                        else -> error("不支持的模块")
                    }
                    check(db.delete(table, "id=?", arrayOf(id.toString())) == 1) { "记录已变更，请重新确认" }
                }
            } else {
                for (edit in plan.edits) when (edit) {
                    is VoiceRecordEdit.Todo -> updateTodo(db, edit.item)
                    is VoiceRecordEdit.Transaction -> updateTransaction(db, edit.item)
                    is VoiceRecordEdit.Account -> updateAccount(db, edit.item)
                    is VoiceRecordEdit.Sleep -> updateSleepRecord(db, edit.item)
                    is VoiceRecordEdit.Vault -> updateVaultEntry(db, edit.item)
                    is VoiceRecordEdit.Table -> db.replaceRow("custom_trackers", edit.item.id, edit.item.values())
                    is VoiceRecordEdit.Entry -> db.replaceRow("custom_tracker_entries", edit.item.id, edit.item.values())
                }
            }
            plan
        }
        // AlarmManager is external to SQLite. Do not touch alarms until the entire transaction commits.
        if (!plan.error && request.module == VoiceNavTarget.TODO) {
            var failed = false
            withContext(Dispatchers.IO) {
                for ((index, id) in plan.ids.withIndex()) {
                    runCatching {
                        if (request.isDestructive) ExactReminderScheduler.cancel(appContext, id)
                        else syncReminder((plan.edits[index] as VoiceRecordEdit.Todo).item)
                    }.onFailure { failed = true }
                }
            }
            if (failed) return plan.copy(message = plan.message + "，部分系统提醒未同步")
        }
        return plan
    }

    private fun AgentAnalysisRecord.values(): ContentValues {
        require(title.isNotBlank())
        return ContentValues().apply {
            put("scope", scope.name)
            put("target_id", targetId)
            put("title", title)
            put("payload_json", payloadJson)
            put("report_markdown", reportMarkdown)
            put("source_engine", sourceEngine)
            put("created_at", createdAtMillis)
        }
    }

    suspend fun addAgentAnalysisRecord(item: AgentAnalysisRecord) = writeBatch { db ->
        db.insertOrThrow("agent_analysis_history", null, item.values())
    }

    suspend fun updateAgentAnalysisRecord(item: AgentAnalysisRecord) = writeBatch { db ->
        db.replaceRow("agent_analysis_history", item.id, item.values())
    }

    suspend fun deleteAgentAnalysisRecord(id: Long) = writeBatch { db ->
        check(db.delete("agent_analysis_history", "id=?", arrayOf(id.toString())) == 1)
    }

    private fun readAgentAnalysisRecords(db: SQLiteDatabase): List<AgentAnalysisRecord> = buildList {
        db.rawQuery("""
            SELECT id, scope, target_id, title, payload_json, report_markdown, source_engine, created_at
            FROM agent_analysis_history ORDER BY created_at DESC, id DESC
        """, null).use { c ->
            while (c.moveToNext()) add(
                AgentAnalysisRecord(
                    id = c.getLong(0),
                    scope = AnalysisScope.valueOf(c.getString(1)),
                    targetId = if (c.isNull(2)) null else c.getLong(2),
                    title = c.getString(3),
                    payloadJson = c.getString(4),
                    reportMarkdown = c.getString(5),
                    sourceEngine = c.getString(6),
                    createdAtMillis = c.getLong(7)
                )
            )
        }
    }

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

    private fun readTransactions(db: SQLiteDatabase, id: Long? = null, fullHistory: Boolean = false): List<FinanceTransaction> {
        val list = mutableListOf<FinanceTransaction>()
        db.rawQuery(
            """
            SELECT id, type, amount_cents, category, account_id, to_account_id, note, occurred_at
            FROM transactions
            ${if (id == null) "" else "WHERE id = ?"}
            ORDER BY occurred_at DESC, id DESC
            ${if (fullHistory) "" else "LIMIT 5000"}
            """.trimIndent(),
            id?.let { arrayOf(it.toString()) }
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
            val tomorrow = nowDate.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
            val monthTx = transactions.filter { it.occurredAtMillis in monthStartMillis until tomorrow }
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
