package com.zelife.android.voice

import com.zelife.android.data.db.LifeDashboardSnapshot
import com.zelife.android.data.model.*
import com.zelife.android.voice.ParsedVoiceIntent.ManageRecord
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

sealed interface VoiceRecordEdit {
    data class Todo(val item: TodoItem) : VoiceRecordEdit
    data class Account(val item: FinanceAccount) : VoiceRecordEdit
    data class Transaction(val item: FinanceTransaction) : VoiceRecordEdit
    data class Sleep(val item: SleepRecord) : VoiceRecordEdit
    data class Table(val item: CustomTracker) : VoiceRecordEdit
    data class Entry(val item: CustomTrackerEntry) : VoiceRecordEdit
    data class Vault(val item: VaultEntry) : VoiceRecordEdit
}

data class VoiceCrudPlan(
    val intent: ManageRecord,
    val message: String,
    val ids: List<Long> = emptyList(),
    val edits: List<VoiceRecordEdit> = emptyList(),
    val childIds: List<Long> = emptyList(),
    val searchText: String = "",
    val error: Boolean = false
) {
    fun preview() = intent.copy(previewIds = ids, previewChildren = childIds, summaryDetail = message)
}

object VoiceRecordCrudEngine {
    const val LOCKED = "请先解锁密码本后再通过语音修改凭证"
    internal fun accessError(request: ManageRecord, unlocked: Boolean): String? = when {
        unlocked || request.module != VoiceNavTarget.VAULT -> null
        request.operation == RecordOperation.EDIT -> LOCKED
        else -> "请先解锁密码本后再操作凭证"
    }

    private val datePattern = Regex("""\d{4}-\d{2}-\d{2}|\d{1,2}月\d{1,2}[日号]|今天|今日|今早|昨天|昨日|昨晚|前天""")
    private val fieldPrefix = Regex("^(重复规则|优先级|用户名|账号|密码|标题|重复|评分|质量|备注|余额|金额|分类|次数|数值|描述|单位|名字|名称|表名)(?:改为|改成|为|是|[:：=])?")

    private fun date(token: String, today: LocalDate): LocalDate = when (token) {
        "今日", "今天", "今早" -> today
        "昨天", "昨日", "昨晚" -> today.minusDays(1)
        "前天" -> today.minusDays(2)
        else -> if ('月' in token) {
            val month = token.substringBefore("月").toInt()
            val day = token.substringAfter("月").dropLast(1).toInt()
            val year = if (month * 100 + day > today.monthValue * 100 + today.dayOfMonth) today.year - 1 else today.year
            LocalDate.of(year, month, day)
        } else LocalDate.parse(token)
    }

    // Normalize legacy actions before showing a preview so every delete follows the same ID checks.
    fun asRecord(action: ParsedVoiceIntent): ManageRecord? = when (action) {
        is ManageRecord -> action
        is ParsedVoiceIntent.DeleteTodo -> ManageRecord(RecordOperation.DELETE, VoiceNavTarget.TODO, action.queryTitle)
        is ParsedVoiceIntent.DeleteLastTransaction -> ManageRecord(RecordOperation.DELETE, VoiceNavTarget.FINANCE,
            "", targetScope = RecordTargetScope.LATEST)
        else -> null
    }

    fun plan(
        intent: ManageRecord,
        snapshot: LifeDashboardSnapshot,
        vaultUnlocked: Boolean = false,
        today: LocalDate = LocalDate.now(),
        zone: ZoneId = ZoneId.systemDefault()
    ): VoiceCrudPlan {
        fun fail(reason: String) = VoiceCrudPlan(intent, reason, error = true)
        val module = intent.module
        val sub = intent.subTarget
        val edit = intent.operation == RecordOperation.EDIT
        val search = intent.operation == RecordOperation.SEARCH
        if (edit && module == VoiceNavTarget.VAULT && !vaultUnlocked) return fail(LOCKED)
        if (sub == RecordSubTarget.ACCOUNT && module != VoiceNavTarget.FINANCE ||
            sub in setOf(RecordSubTarget.TRACKER_ENTRY, RecordSubTarget.TRACKER_TABLE) && module != VoiceNavTarget.TRACKERS)
            return fail("记录类型与模块不符")
        val label = recordLabel(module, sub)
        val token = datePattern.find(intent.query)?.value
        val day = try {
            token?.let { date(it, today) }
        } catch (_: DateTimeException) {
            return fail("日期无效，请核对年月日")
        }
        val key = intent.query.replaceFirst(token ?: "", "").trim('的', ' ')
        val prefix = if (intent.field.isBlank()) fieldPrefix.find(intent.replacement) else null
        val field = intent.field.ifBlank { prefix?.groupValues?.get(1).orEmpty() }
        val value = intent.replacement.removePrefix(prefix?.value.orEmpty()).trim()
        if (edit && value.isBlank()) return fail("请补充修改内容")
        fun local(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
        fun onDay(ms: Long) = day == null || local(ms) == day
        fun contains(q: String, vararg values: String) = q.isBlank() || values.any { it.contains(q, true) }
        fun money(cents: Long) = Formatters.formatCurrency(cents, snapshot.settings.hideAmounts)
        fun number() = ChineseSpeechNormalizer.normalize("改为$value").removePrefix("改为").trim()
        fun cents() = number().removeSuffix("元").removeSuffix("块").toBigDecimal().movePointRight(2).longValueExact()
        fun invalid(): Nothing = throw IllegalArgumentException()
        fun <T> select(
            rows: List<T>, id: (T) -> Long, describe: (T) -> String,
            total: Int = rows.size, stats: (List<T>) -> String = { "" },
            searchKey: String = key, update: (T) -> VoiceRecordEdit
        ): VoiceCrudPlan {
            val targets = if (intent.targetScope == RecordTargetScope.LATEST) rows.take(1) else rows
            val ids = targets.map(id)
            if (search) return VoiceCrudPlan(intent, "查到 ${ids.size} 条$label" + stats(targets), ids, searchText = searchKey)
            if (targets.isEmpty()) return fail("未找到匹配的$label")
            if (targets.size > 1 && intent.targetScope != RecordTargetScope.ALL)
                return fail("匹配到 ${targets.size} 条$label，请指定最新一条或明确说全部")
            val detail = if (targets.size == 1) describe(targets.single()) else key
            val target = "$label ${ids.size} 条" + if (detail.isBlank()) "" else " · $detail"
            if (edit) {
                val changes = try {
                    targets.map(update)
                } catch (_: IllegalArgumentException) {
                    return fail("请检查${label}的字段或数值")
                } catch (_: ArithmeticException) {
                    return fail("金额超出范围或精度超过两位小数")
                }
                return VoiceCrudPlan(intent, "已修改$target", ids, changes)
            }
            val idSet = ids.toSet()
            val children = if (sub == RecordSubTarget.TRACKER_TABLE)
                snapshot.customTrackerEntries.filter { it.trackerId in idSet }.map { it.id }.sorted() else emptyList()
            if (intent.previewIds != null && (ids != intent.previewIds || children != intent.previewChildren))
                return fail("目标记录已变化，请重新解析并确认")
            val cascade = if (children.isEmpty()) "" else "，同时删除 ${children.size} 条打卡"
            return VoiceCrudPlan(intent, "将删除$target$cascade，剩余 ${total - ids.size} 条", ids, childIds = children)
        }

        return when (module) {
            VoiceNavTarget.SLEEP -> {
                val all = snapshot.sleepRecords
                val rows = all.filter { contains(key, it.note) }
                    .sortedWith(compareByDescending<SleepRecord> { it.wakeTimeMillis }.thenByDescending { it.id })
                // A night is named by bedtime. Calendar days prefer wake time; never combine adjacent nights.
                val matches = if (token == "昨晚") rows.filter { onDay(it.bedTimeMillis) }
                    .ifEmpty { rows.filter { onDay(it.wakeTimeMillis) } }
                else rows.filter { onDay(it.wakeTimeMillis) }.ifEmpty { rows.filter { onDay(it.bedTimeMillis) } }
                select(matches, { it.id }, { "${local(it.wakeTimeMillis)} ${Formatters.formatTimeOnly(it.wakeTimeMillis)} 起床" },
                    all.size) { row ->
                    VoiceRecordEdit.Sleep(when (field) {
                        "评分", "质量" -> row.copy(qualityScore = number().removeSuffix("分").toInt().also { require(it in 1..5) })
                        "备注", "" -> row.copy(note = value)
                        else -> invalid()
                    })
                }
            }
            VoiceNavTarget.TODO -> {
                val completed = when {
                    "未完成" in key -> false
                    "已完成" in key -> true
                    else -> null
                }
                val title = key.replace(Regex("已完成|未完成"), "").trim('的')
                val rows = snapshot.todos.filter {
                    (completed == null || it.isCompleted == completed) && onDay(it.dueAtMillis ?: it.remindAtMillis ?: it.createdAtMillis) &&
                        contains(title, it.title, it.notes, it.category)
                }.sortedWith(compareByDescending<TodoItem> { it.createdAtMillis }.thenByDescending { it.id })
                val exact = rows.filter { it.title.equals(title, true) }
                select(if (!search && intent.targetScope == RecordTargetScope.MATCH && exact.isNotEmpty()) exact else rows,
                    { it.id }, { it.title }, snapshot.todos.size, searchKey = title) { row ->
                    VoiceRecordEdit.Todo(when (field) {
                        "", "标题", "名称", "名字" -> row.copy(title = value)
                        "备注" -> row.copy(notes = value)
                        "优先级" -> row.copy(priority = when (value) {
                            "高", "重要", "高优先级", "紧急" -> TodoPriority.HIGH
                            "低", "低优先级" -> TodoPriority.LOW
                            "普通", "中", "正常" -> TodoPriority.NORMAL
                            else -> invalid()
                        })
                        "重复规则", "重复" -> row.copy(repeatRule = RepeatRule.entries.firstOrNull {
                            it.label == value.replace("每日", "每天").replace("取消重复", "不重复")
                        } ?: invalid())
                        else -> invalid()
                    })
                }
            }
            VoiceNavTarget.FINANCE -> if (sub == RecordSubTarget.ACCOUNT) {
                if (day != null) return fail("账户没有交易日期，请指定账户名称")
                val rows = snapshot.accounts.filter {
                    contains(key, it.name, it.type.label) || key == "银行卡" && it.type == AccountType.BANK
                }.sortedByDescending { it.id }
                select(rows, { it.id }, { it.name }, snapshot.accounts.size,
                    stats = { "，余额合计 " + money(it.sumOf { a -> a.balanceCents }) }) { row ->
                    VoiceRecordEdit.Account(when (field) {
                        "余额", "金额" -> row.copy(balanceCents = cents())
                        "", "账户名", "名称", "名字" -> row.copy(name = value)
                        else -> invalid()
                    })
                }
            } else {
                val type = TransactionType.entries.firstOrNull { it.label in key }
                val term = key.replace(type?.label.orEmpty(), "").trim('的')
                val names = snapshot.accounts.associate { it.id to it.name }
                val rows = snapshot.transactions.filter {
                    onDay(it.occurredAtMillis) && (type == null || type == it.type) &&
                        contains(term, it.category, it.note, names[it.accountId].orEmpty(), names[it.toAccountId].orEmpty())
                }.sortedWith(compareByDescending<FinanceTransaction> { it.occurredAtMillis }.thenByDescending { it.id })
                select(rows, { it.id }, { "${it.category} ${money(it.amountCents)}" }, snapshot.transactions.size,
                    stats = { "，合计 " + money(it.sumOf { tx -> tx.amountCents }) }, searchKey = term) { row ->
                    VoiceRecordEdit.Transaction(when (field) {
                        "金额" -> row.copy(amountCents = cents().also { require(it > 0) })
                        "分类" -> row.copy(category = value)
                        "备注" -> row.copy(note = value)
                        "" -> if (value.first().isDigit() || value.endsWith("元"))
                            row.copy(amountCents = cents().also { require(it > 0) }) else row.copy(note = value)
                        else -> invalid()
                    })
                }
            }
            VoiceNavTarget.TRACKERS -> {
                val trackers = snapshot.customTrackers
                val alias = trackers.flatMap { it.aliases }.filter { key.contains(it, true) }.maxByOrNull { it.length }
                val tables = trackers.filter { t -> t.aliases.any { it.equals(alias, true) } }
                if (!search && tables.size > 1) return fail("打卡表别名重复，请指定完整表名")
                if (sub == RecordSubTarget.TRACKER_TABLE) {
                    val rows = trackers.filter { t -> onDay(t.createdAtMillis) && t.aliases.any { contains(key, it) } }
                        .sortedWith(compareByDescending<CustomTracker> { it.createdAtMillis }.thenByDescending { it.id })
                    select(rows, { it.id }, { it.name }, trackers.size) { row ->
                        VoiceRecordEdit.Table(when (field) {
                            "", "名称", "名字", "表名" -> row.copy(name = value)
                            "描述" -> row.copy(description = value)
                            "单位" -> row.copy(unit = value)
                            else -> invalid()
                        })
                    }
                } else {
                    val tableIds = tables.map { it.id }.toSet()
                    val term = if (alias == null) key else key.replaceFirst(alias, "", true).trim('的')
                    val rows = snapshot.customTrackerEntries.filter {
                        (alias == null || it.trackerId in tableIds) && (day == null || it.occurredDate == day.toString()) &&
                            contains(term, it.note)
                    }.sortedWith(compareByDescending<CustomTrackerEntry> { it.occurredDate }
                        .thenByDescending { it.occurredAtMillis }.thenByDescending { it.id })
                    select(rows, { it.id }, { row ->
                        "${trackers.find { it.id == row.trackerId }?.name.orEmpty()} ${row.occurredDate}"
                    }, snapshot.customTrackerEntries.size) { row ->
                        val unit = trackers.find { it.id == row.trackerId }?.unit.orEmpty()
                        VoiceRecordEdit.Entry(when (field) {
                            "次数" -> row.copy(count = number().removeSuffix("次").toInt().also { require(it > 0) })
                            "数值" -> row.copy(numericValue = number().removeSuffix(unit).toDouble().also { require(it.isFinite()) })
                            "备注" -> row.copy(note = value)
                            "" -> if (value.endsWith("次")) row.copy(count = number().dropLast(1).toInt().also { require(it > 0) })
                                else row.copy(note = value)
                            else -> invalid()
                        })
                    }
                }
            }
            VoiceNavTarget.VAULT -> {
                val rows = snapshot.vaultEntries.filter {
                    onDay(it.updatedAtMillis) && contains(key, it.serviceName, it.username, it.website)
                }.sortedWith(compareByDescending<VaultEntry> { it.updatedAtMillis }.thenByDescending { it.id })
                if (edit && rows.any { it.passwordPlain.isBlank() }) return fail(LOCKED)
                select(rows, { it.id }, { it.serviceName }, snapshot.vaultEntries.size) { row ->
                    VoiceRecordEdit.Vault(when (field) {
                        "", "密码" -> row.copy(passwordPlain = value)
                        "账号", "用户名" -> row.copy(username = value)
                        "备注" -> row.copy(notes = value)
                        else -> invalid()
                    })
                }
            }
            else -> fail("请指定要操作的业务模块")
        }
    }
}
