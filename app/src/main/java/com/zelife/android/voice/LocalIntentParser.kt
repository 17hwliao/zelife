package com.zelife.android.voice

import com.zelife.android.data.model.*
import com.zelife.android.voice.ParsedVoiceIntent.*
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.roundToLong

/**
 * Deterministic, zero-latency Chinese natural language parser so "say one sentence to
 * schedule a minute-exact reminder / log expense / store password / log sleep" works offline
 * immediately and serves as a reliable fallback when cloud Voice/LLM APIs are offline.
 */
object LocalIntentParser {

    private val pages = linkedMapOf(
        VoiceNavTarget.TRACKERS to Regex("自定义记录表?|记录表|打卡表|自定义"),
        VoiceNavTarget.VAULT to Regex("密码本|密码库"),
        VoiceNavTarget.FINANCE to Regex("财务|资金|账本|记账|花销|消费|流水|账单|账户"),
        VoiceNavTarget.SLEEP to Regex("睡眠|作息"),
        VoiceNavTarget.TODO to Regex("待办|任务|日程"),
        VoiceNavTarget.SETTINGS to Regex("设置"),
        VoiceNavTarget.TODAY to Regex("今日|今天|首页|主页")
    )

    fun parseAll(
        rawText: String,
        context: VoiceRoutingContext = VoiceRoutingContext(),
        now: LocalDateTime = LocalDateTime.now(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): VoiceCommandPlan {
        val parts = mutableListOf<String>()
        var start = 0
        // Once a password starts, its entire tail is opaque, including punctuation and conjunctions.
        val secret = Regex("密码(?!本|库)").find(rawText)?.range?.first ?: rawText.length
        Regex("""然后|另外|顺便|同时|并且|再(?!见|次|说)|[；;。\n]""").findAll(rawText.take(secret)).forEach {
            parts.add(rawText.substring(start, it.range.first).trim('，', ',', ' '))
            start = it.range.last + 1
        }
        parts.add(rawText.substring(start).trim())
        var ctx = context
        val actions = parts.filter { it.isNotBlank() }.map { part ->
            val action = runCatching { parse(part, now, zoneId, ctx) }.getOrElse {
                Unrecognized(part, "请检查日期、金额或记录目标")
            }
            if (action is CreateCustomTracker) ctx = ctx.copy(customTrackers = ctx.customTrackers +
                CustomTracker(name = action.name, description = action.description, mode = action.mode,
                    unit = action.unit, voiceKeywords = action.voiceKeywords))
            action
        }
        return VoiceCommandPlan(actions.ifEmpty { listOf(Unrecognized(rawText, "请说出指令")) })
    }

    private val deleteVerb = Regex("删除|删掉|移除|清除|清空|撤销|撤回|删了")
    private val crudPrefix = Regex("^(?:${deleteVerb.pattern}|修改|更新|编辑|调整|查询|搜索|查找|查看|看看|查一下)")
    private val changeVerb = Regex("修改为|更新为|调整为|改名为|改名字为|改为|改成|设为|变为|改到|调成|设置为|改名叫|改名成")
    private val latest = Regex("当前|最新|最近|上[一1]条|第[一1]条|这条|这笔|上[一1]笔|最后[一1]笔|刚才|[一1]条|[一1]笔")
    private val tables = Regex("自定义记录表|自定义表|打卡表|记录表")
    private val entries = Regex("打卡记录|打卡历史|记录条目|打卡条目|打卡")
    private val vault = Regex("密码本|密码库|密码条目|凭证|密码")
    private val sleep = Regex("睡眠历史|睡眠记录|睡眠|作息记录|作息")
    private val bills = Regex("记账记录|流水|账单|花销|消费|支出|收入|转账|记账")
    private val accounts = Regex("账户|账号|银行卡|储蓄卡|微信零钱|支付宝|信用卡")
    private val todos = Regex("待办事项|待办|任务|日程|提醒|已完成|未完成")
    private val editField = Regex("(重复规则|优先级|用户名|账号|账户名|密码|标题|重复|评分|质量|备注|余额|金额|分类|次数|数值|描述|单位|名字|名称|表名)$")

    private fun parseCrud(raw: String, ctx: VoiceRoutingContext): ParsedVoiceIntent? {
        val command = raw.replaceFirst(Regex("^全部清空"), "清空")
        val prefix = crudPrefix.find(command)?.value
        val body = command.removePrefix(prefix.orEmpty()).removePrefix("把").removePrefix("将").trim()
        if (prefix == null && !raw.startsWith("把") && !raw.startsWith("将") &&
            Regex("^(保存|新增|新建|记录|添加|提醒|创建)").containsMatchIn(raw)) return null
        val tail = deleteVerb.findAll(body).lastOrNull { it.range.last == body.lastIndex }
        val change = changeVerb.find(body)
        if (prefix == null && !raw.startsWith("把") && !raw.startsWith("将") && change == null && tail == null) return null
        val op = when {
            prefix != null && deleteVerb.matches(prefix) -> RecordOperation.DELETE
            prefix in listOf("查询", "搜索", "查找", "查看", "看看", "查一下") -> RecordOperation.SEARCH
            change != null || prefix != null -> RecordOperation.EDIT
            tail != null -> RecordOperation.DELETE
            else -> return null
        }
        fun invalid() = Unrecognized(raw, "请说清要操作的模块、记录和修改内容")
        val separator = if (op == RecordOperation.EDIT) change ?: Regex("为|成|是").find(body) else null
        val target = when (op) {
            RecordOperation.EDIT -> body.take(separator?.range?.first ?: body.length)
            RecordOperation.DELETE -> body.removeSuffix(tail?.value.orEmpty())
            else -> body
        }.replace(Regex("\\s+"), "")
        if (Regex("预算|睡眠目标|目标睡眠|睡眠时长|作息目标|起床目标|入睡目标|主题|音效|模式").containsMatchIn(target) &&
            op == RecordOperation.EDIT && !vault.containsMatchIn(target)) return null
        if (target.endsWith("标记") || body.endsWith("设为已完成")) return null
        val value = separator?.let { body.substring(it.range.last + 1).trim() }.orEmpty()
        val field = if (op == RecordOperation.EDIT) editField.find(target)?.value.orEmpty() else ""
        val alias = ctx.customTrackers.flatMap { it.aliases }.filter { target.contains(it, true) }.maxByOrNull { it.length }
        val account = ctx.accounts.any { it.name.isNotBlank() && target.contains(it.name, true) }
        val module = when {
            vault.containsMatchIn(target) -> VoiceNavTarget.VAULT
            tables.containsMatchIn(target) -> VoiceNavTarget.TRACKERS
            sleep.containsMatchIn(target) -> VoiceNavTarget.SLEEP
            todos.containsMatchIn(target) -> VoiceNavTarget.TODO
            bills.containsMatchIn(target) -> VoiceNavTarget.FINANCE
            entries.containsMatchIn(target) || alias != null -> VoiceNavTarget.TRACKERS
            ctx.activeTab == VoiceNavTarget.VAULT && field in listOf("用户名", "账号") -> VoiceNavTarget.VAULT
            accounts.containsMatchIn(target) || account -> VoiceNavTarget.FINANCE
            Regex("上[一1]笔|最近[一1]?笔|最后[一1]笔").containsMatchIn(target) -> VoiceNavTarget.FINANCE
            ctx.pendingTodos.any { it.title == target.removeSuffix(field) } -> VoiceNavTarget.TODO
            ctx.activeTab != VoiceNavTarget.TODAY && ctx.activeTab != VoiceNavTarget.SETTINGS -> ctx.activeTab
            else -> return if (prefix != null || tail != null) invalid() else null
        }
        if (op == RecordOperation.EDIT && module == VoiceNavTarget.TODO && field.isBlank() &&
            Regex("点|分钟|小时|明天|后天|\\d:").containsMatchIn(value)) return null
        if (op == RecordOperation.EDIT && value.isBlank()) return invalid()
        if (target.isBlank()) return invalid()
        // A table name can qualify its entries. An entry selector must never drop the parent table.
        val outsideTable = target.replace(tables, "")
        val entrySelector = entries.containsMatchIn(outsideTable) ||
            Regex("""历史|记录|今天|今日|今早|昨天|昨日|昨晚|前天|\d+月\d+|\d{4}-\d{2}-\d{2}|[一1这]条|次数|数值""")
                .containsMatchIn(outsideTable)
        val sub = when {
            module == VoiceNavTarget.FINANCE && !bills.containsMatchIn(target) &&
                (accounts.containsMatchIn(target) || account || field == "余额") -> RecordSubTarget.ACCOUNT
            module == VoiceNavTarget.TRACKERS && tables.containsMatchIn(target) && !entrySelector -> RecordSubTarget.TRACKER_TABLE
            module == VoiceNavTarget.TRACKERS -> RecordSubTarget.TRACKER_ENTRY
            else -> RecordSubTarget.DEFAULT
        }
        val all = prefix == "清空" || tail?.value == "清空" || Regex("全部|所有").containsMatchIn(target)
        val hasLatest = latest.containsMatchIn(target)
        var q = target.removeSuffix(field)
            .replace(Regex("全部清空|全部|所有"), "").replace(latest, "")
        q = when (module) {
            VoiceNavTarget.SLEEP -> q.replace(sleep, "")
            VoiceNavTarget.TODO -> q.replace(Regex("待办事项|待办|任务|日程|提醒"), "")
            VoiceNavTarget.FINANCE -> q.replace(Regex("账户|账号|记账记录|流水|账单|记账|资金"), "")
                .replace(Regex("花销|消费"), "支出")
            VoiceNavTarget.TRACKERS -> q.replace(tables, "").replace(entries, "")
            VoiceNavTarget.VAULT -> q.replace(vault, "")
            else -> return invalid()
        }
        q = q.replace(Regex("历史|记录|条目"), "").trim('的', ' ', '，', ',')
        if (module != VoiceNavTarget.VAULT) q = ChineseSpeechNormalizer.normalize(q)
        val scope = when {
            all || op == RecordOperation.DELETE && q == "已完成" && !hasLatest -> RecordTargetScope.ALL
            hasLatest || q.isBlank() && op != RecordOperation.SEARCH -> RecordTargetScope.LATEST
            else -> RecordTargetScope.MATCH
        }
        if (module == VoiceNavTarget.TODO && op == RecordOperation.DELETE && scope == RecordTargetScope.MATCH &&
            ctx.pendingTodos.any { it.title == q }) return DeleteTodo(q)
        if (module == VoiceNavTarget.FINANCE && op == RecordOperation.DELETE && scope == RecordTargetScope.LATEST &&
            sub == RecordSubTarget.DEFAULT && q.isEmpty() && prefix in listOf("撤回", "撤销")) return DeleteLastTransaction()
        return ManageRecord(op, module, q, value, scope, sub, field)
    }

    private fun operation(text: String, ctx: VoiceRoutingContext, now: LocalDateTime, zone: ZoneId): ParsedVoiceIntent? {
        fun has(pattern: String) = Regex(pattern).containsMatchIn(text)
        fun invalid() = Unrecognized(text, "请明确指定要操作的记录和数值")
        val page = pages.entries.firstOrNull { it.value.containsMatchIn(text) }?.key
        if (has("锁定|锁上|上锁|^锁") && page == VoiceNavTarget.VAULT) return LockVault()
        if (has("^(打开|进入|切到|切换到|跳到|返回|去|回到)") && page != null && !has("主题|音效|模式|打码")) return NavigateTo(page)
        if (has("深色|暗色|夜间模式|黑暗模式")) return UpdateTheme(ThemePreference.DARK)
        if (has("浅色|亮色|白天模式")) return UpdateTheme(ThemePreference.LIGHT)
        if (has("跟随系统")) return UpdateTheme(ThemePreference.SYSTEM)
        if (has("音效|按钮声音|按键声音") && has("开启|打开|关闭|关掉|禁用|启用")) return SetButtonSound(!has("关闭|关掉|禁用"))
        if (has("打码|隐藏金额|显示金额|隐藏余额|显示余额|隐私模式|金额隐藏|金额显示"))
            return SetHideAmounts(!has("取消|关闭|显示|解除"))
        if (has("^(?:开始|我要|准备)?(?:入睡|睡觉|睡了|睡眠打卡开始)|^晚安|^上床睡觉")) return ToggleSleepClock(SleepClockVoiceAction.START_SLEEP)
        if (has("^(起床|我醒|早安|醒了|结束睡眠|睡醒)")) return ToggleSleepClock(SleepClockVoiceAction.WAKE_UP)
        if (has("睡眠打卡|打卡睡眠")) return ToggleSleepClock(SleepClockVoiceAction.TOGGLE)
        if (has("睡眠目标|目标睡眠|睡眠时长|作息目标|目标作息|入睡目标|起床目标|目标入睡|目标起床")) {
            val hours = Regex("""(\d+(?:\.\d+)?)个?小时(半)?""").find(text)
            val mins = Regex("""(\d+)分钟""").find(text)?.groupValues?.get(1)?.toInt()
            val duration = if (hours == null && mins == null) null else
                ((hours?.groupValues?.get(1)?.toDouble() ?: 0.0) * 60).toInt() + (mins ?: 0) +
                    (if (hours?.groupValues?.get(2) == "半") 30 else 0)
            val times = Regex("""(?:晚上|早上|下午|凌晨)?\d{1,2}(?:点|:|：)\d{0,2}分?""").findAll(text).map {
                val ms = parseExactReminderTime(it.value, now, zone)!!
                java.time.Instant.ofEpochMilli(ms).atZone(zone).toLocalTime().toSecondOfDay() / 60
            }.toList()
            if (duration == null && times.isEmpty() || duration != null && duration !in 1..1440) return invalid()
            val wakeOnly = times.size == 1 && has("起床|早起")
            return UpdateSleepTarget(duration ?: ctx.sleepTargetMinutes, times.firstOrNull()?.takeUnless { wakeOnly },
                if (wakeOnly) times.first() else times.getOrNull(1))
        }
        if (has("^(新建|创建|新增|添加)(一个|个)?(自定义|记录表|打卡表|.*记录表$)")) {
            val rest = text.replace(Regex("^(新建|创建|新增|添加)(一个|个)?(自定义)?(记录表|打卡表|记录|表)?(叫做|叫|名为)?"), "")
            val name = rest.split(Regex("描述|用途|单位|关键词|触发词|模式|[，,]")).first().removeSuffix("记录表").trim()
            if (name.isBlank()) return invalid()
            fun field(key: String) = Regex("(?:$key)(?:为|是|叫|[:：])?(.+?)(?=描述|单位|关键词|触发词|模式|[，,]|$)")
                .find(rest)?.groupValues?.get(1)?.trim().orEmpty()
            val unit = field("单位")
            val mode = when {
                has("时长|分钟|小时") -> TrackerMode.DURATION
                has("事件|日期") -> TrackerMode.EVENT
                has("数值") || unit.isNotBlank() && unit != "次" -> TrackerMode.VALUE
                else -> TrackerMode.COUNT
            }
            return CreateCustomTracker(name, field("描述|用途"), mode, unit.ifBlank { mode.defaultUnit }, field("关键词|触发词"))
        }
        val matches = ctx.customTrackers.mapNotNull { tracker ->
            tracker.aliases.filter { text.substringBefore("备注").contains(it, true) }.maxByOrNull { it.length }?.let { tracker to it }
        }.sortedByDescending { it.second.length }
        val tracker = matches.firstOrNull()?.first
        if (matches.size > 1 && matches[0].second.length == matches[1].second.length) return invalid()
        if (has("分析|生成.*报告|总结|复盘一下") && !has("提醒")) return when {
            tracker != null -> RunAnalysis(AnalysisScope.CUSTOM_TRACKER, tracker.name)
            page == VoiceNavTarget.FINANCE -> RunAnalysis(AnalysisScope.FINANCE)
            page == VoiceNavTarget.SLEEP -> RunAnalysis(AnalysisScope.SLEEP)
            has("生活|综合|全部|整体") -> RunAnalysis(AnalysisScope.LIFE_OVERVIEW)
            else -> invalid()
        }
        if (has("^(取消|撤销|撤回)(上一笔|最近一笔|最后一笔|刚才.*账)")) return DeleteLastTransaction()
        val completeByPrefix = Regex("""^(?:把|将)(?:待办事项|待办|任务)?(.+?)(?:标记为?已完成|设为?已完成|标记完成|打勾|勾掉|完成了?)$""").find(text)
        if (completeByPrefix != null && !has("预算|账户|目标|设置|主题|音效|模式")) {
            val query = completeByPrefix.groupValues[1].trim()
            if (query.isNotBlank()) return CompleteTodo(query)
        }
        val delay = Regex("""^(?:把|将)?(?:待办|任务)?(.+?)(?:推迟到?|延后到?|改到|改为|改期到?|挪到)(.+)$""").find(text)
        if (delay != null && !has("预算|账户|目标|设置")) {
            val (title, time) = delay.destructured
            val cleanTitle = title.removeSuffix("的提醒").trim()
            val relative = time.endsWith("分钟") || time.endsWith("小时")
            val base = ctx.pendingTodos.singleOrNull { t -> t.title.contains(cleanTitle) }?.remindAtMillis?.let { ms ->
                LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(ms), zone)
            } ?: now
            val target = parseExactReminderTime(if (relative) time + "后" else time, if (relative) base else now, zone)
            if (target != null) return RescheduleTodo(cleanTitle, target)
        }
        Regex("""^(完成|已完成|勾选|推迟|延后|改期)(?:了)?(?:待办事项|待办|任务)?(.+)$""").find(text)?.let {
            val (verb, query) = it.destructured
            if (verb in listOf("推迟", "延后", "改期")) {
                val q = query.split(Regex("到|至|(?=明天|后天|今天|下午|晚上|\\d+分钟|\\d+小时)"), limit = 2)
                val title = q.first()
                val time = q.getOrNull(1) ?: return invalid()
                val base = ctx.pendingTodos.singleOrNull { t -> t.title.contains(title) }?.remindAtMillis?.let { ms ->
                    LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(ms), zone)
                } ?: now
                val relative = time.endsWith("分钟") || time.endsWith("小时")
                return RescheduleTodo(title, parseExactReminderTime(if (relative) time + "后" else time,
                    if (relative) base else now, zone) ?: return invalid())
            }
            return CompleteTodo(query)
        }
        if (tracker != null && !has("提醒|待办|任务")) return logTracker(text, tracker, now.toLocalDate())
        return financeOperation(text, ctx)
    }

    private fun logTracker(text: String, tracker: CustomTracker, today: LocalDate): ParsedVoiceIntent {
        val raw = text.substringBefore("备注")
        val md = Regex("""(\d{1,2})月(\d{1,2})[日号]""").find(raw)
        val date = when {
            md != null -> LocalDate.of(today.year, md.groupValues[1].toInt(), md.groupValues[2].toInt())
                .let { if (it > today) it.minusYears(1) else it }
            "前天" in raw -> today.minusDays(2)
            "昨天" in raw || "昨日" in raw || "昨晚" in raw -> today.minusDays(1)
            "上周" in raw -> {
                val weekday = "一二三四五六日天".indexOf(raw.substringAfter("上周").firstOrNull() ?: ' ')
                if (weekday < 0) today.minusWeeks(1) else today.minusWeeks(1).with(java.time.DayOfWeek.of(minOf(weekday + 1, 7)))
            }
            else -> today
        }
        val unit = Regex.escape(tracker.unit)
        val explicitCount = Regex("""(\d+)(?:次|遍)""").find(raw)?.groupValues?.get(1)?.toInt()
        val unitCount = if (explicitCount == null && tracker.mode == TrackerMode.COUNT && tracker.unit != "次") {
            Regex("""(\d+)(?:个)?$unit""").find(raw)?.groupValues?.get(1)?.toInt()
        } else null
        val count = explicitCount ?: unitCount ?: 1
        val number = Regex("""(-?\d+(?:\.\d+)?)(?:个)?($unit|公里|千米|杯|页|小时|分钟|步|组)""").find(raw)
        val value = if (tracker.mode == TrackerMode.COUNT && (tracker.unit == "次" || unitCount != null)) null else number?.let {
            val amount = it.groupValues[1].toDouble()
            when {
                it.groupValues[2] == "小时" && tracker.unit == "分钟" -> amount * 60
                it.groupValues[2] == "分钟" && tracker.unit == "小时" -> amount / 60
                else -> amount
            }
        }
        if (count <= 0 || value?.isFinite() == false) return Unrecognized(text, "请检查数量")
        return LogCustomTracker(tracker.name, count, value, date.toString(), text.substringAfter("备注", "").trim())
    }

    private fun financeOperation(text: String, ctx: VoiceRoutingContext): ParsedVoiceIntent? {
        fun money(raw: String) = Regex("""\d+(?:\.\d{1,2})?""").find(raw)?.value?.toBigDecimal()?.movePointRight(2)?.longValueExact()
        if ("预算" in text) return money(text.substringAfter("预算"))?.let { UpdateMonthlyBudget(it) }
        Regex("""^(?:新建|新增|创建|添加)(?:一个|个)?(?:账户|账号)(?:名为|叫)?([^，,]+?)(?:初始余额|余额|初始金额|，|,|$)""").find(text)?.let {
            val name = it.groupValues[1].trim()
            val type = AccountType.entries.firstOrNull { t -> name.contains(t.label) } ?: AccountType.BANK
            return CreateAccount(name, type, money(text.substringAfter(name)) ?: 0)
        }
        val names = (ctx.accounts.map { it.name } + AccountType.entries.map { it.label } + "银行卡")
            .distinct().sortedByDescending { it.length }
        if (Regex("转账|转给|转到|转入|转出|转了|从.+转").containsMatchIn(text)) {
            val found = Regex(names.joinToString("|") { Regex.escape(it) }).findAll(text).map { it.value }.toList()
            val amount = money(names.fold(text) { r, name -> r.replace(name, "") })
            if (found.size != 2 || found[0] == found[1] || amount == null || amount <= 0) return Unrecognized(text, "请说出转出、转入账户及转账金额")
            return CreateTransaction(TransactionType.TRANSFER, amount, "转账", found[0], text,
                "转账 " + Formatters.formatCurrency(amount), found[0] + " → " + found[1], found[1])
        }
        return null
    }

    fun parse(
        rawText: String,
        now: LocalDateTime = LocalDateTime.now(),
        zoneId: ZoneId = ZoneId.systemDefault(),
        context: VoiceRoutingContext = VoiceRoutingContext()
    ): ParsedVoiceIntent {
        val raw = rawText.trim().replace(Regex("^(请帮我|麻烦|帮我|请)"), "")
        if ("密码" in raw && Regex("^(保存|记录|记一下|存一下|添加|新增)").containsMatchIn(raw)) {
            return tryParseVault(raw) ?: Unrecognized(raw, "请补充密码")
        }
        parseCrud(raw, context)?.let { return it }
        if ("密码" in raw && !Regex("^(打开|进入|切换到|切到|去|跳到|锁|上锁)").containsMatchIn(raw)) {
            return Unrecognized(raw, "请明确说出保存、查询、修改或删除凭证")
        }
        val text = ChineseSpeechNormalizer.normalize(raw).trim()
        if (text.isBlank()) {
            return ParsedVoiceIntent.Unrecognized(text, "请输入或说出想要记录的内容")
        }

        operation(text, context, now, zoneId)?.let { return it }
        if ("提醒" in text || "待办" in text) tryParseTodo(text, now, zoneId)?.let { return it }
        tryParseSleep(text, now, zoneId)?.let { return it }
        tryParseFinance(text)?.let { tx ->
            val account = context.accounts.filter { it.name in text }.maxByOrNull { it.name.length }
            return if (account == null) tx else tx.copy(accountHint = account.name, summaryDetail = "备注：$text · 账户：${account.name}")
        }
        tryParseTodo(text, now, zoneId)?.let { return it }

        return ParsedVoiceIntent.Unrecognized(
            rawText = text,
            suggestion = "试试说：“明天早上八点半提醒我开会”、“午饭花了三十八块五用支付宝”、“保存GitHub账号tom密码Abc#1234”或“昨晚十一点二十睡到今早七点十分”"
        )
    }

    private fun tryParseVault(text: String): ParsedVoiceIntent.CreateVaultEntry? {
        if (!text.contains("密码")) return null
        val passRegex = Regex("""密码(?!本|库)(?:是|为|:|：|\s)*(.+)""")
        val passMatch = passRegex.find(text) ?: return null
        val password = passMatch.groupValues[1].trim()
        if (password.isBlank()) return null

        val userRegex = Regex("""(?:账号|账户|用户名|邮箱)(?:是|为|:|：|\s)*([^\s，。,;；]+?)(?=密码|$)""")
        val username = userRegex.find(text)?.groupValues?.get(1)?.trim().orEmpty().ifBlank { "默认账号" }

        val prefix = text.substring(0, passMatch.range.first)
            .replace(userRegex, "")
            .replace(Regex("""^(请帮我|帮我|请)?(保存|记录|记一下|存一下|添加|新增)(一条)?"""), "")
            .replace(Regex("""的?(登录)?$"""), "")
            .trim()
        val serviceName = prefix.ifBlank { "个人账号" }

        val category = when {
            serviceName.contains("银行") || serviceName.contains("支付") || serviceName.contains("招商") -> VaultCategory.FINANCE
            serviceName.contains("服务器") || serviceName.contains("SSH", true) || serviceName.contains("Linux", true) -> VaultCategory.SERVER
            serviceName.contains("GitHub", true) || serviceName.contains("公司") || serviceName.contains("办公") -> VaultCategory.WORK
            serviceName.contains("微信") || serviceName.contains("QQ", true) || serviceName.contains("微博") -> VaultCategory.SOCIAL
            else -> VaultCategory.COMMON
        }

        return ParsedVoiceIntent.CreateVaultEntry(
            serviceName = serviceName,
            username = username,
            passwordPlain = password,
            category = category,
            summaryTitle = "加密存入密码本 · $serviceName",
            summaryDetail = "账号：$username · 密码将经 Android Keystore AES-256 加密保存"
        )
    }

    private fun tryParseSleep(
        text: String,
        now: LocalDateTime,
        zoneId: ZoneId
    ): ParsedVoiceIntent.CreateSleepRecord? {
        val isSleep = text.contains("睡") || text.contains("入睡") || text.contains("起床")
        if (!isSleep) return null
        if (text.contains("提醒")) return null

        val timeRegex = Regex("""(\d{1,2})\s*(?:点|:|：)\s*(\d{1,2}|半)?\s*分?""")
        val matches = timeRegex.findAll(text).toList()
        if (matches.size < 2) return null

        fun parseMatch(m: MatchResult, defaultPmIfSmall: Boolean): LocalTime {
            var h = m.groupValues[1].toInt().coerceIn(0, 23)
            val minRaw = m.groupValues[2]
            val min = when {
                minRaw == "半" -> 30
                minRaw.isNotEmpty() -> minRaw.toInt().coerceIn(0, 59)
                else -> 0
            }
            if (defaultPmIfSmall && h in 8..11 && text.contains("晚")) {
                h += 12
            }
            return LocalTime.of(h, min)
        }

        val bedTime = parseMatch(matches[0], defaultPmIfSmall = true)
        val wakeTime = parseMatch(matches[1], defaultPmIfSmall = false)

        val wakeDate = if (text.contains("前天")) now.toLocalDate().minusDays(1) else now.toLocalDate()
        val bedDate = if (bedTime.isAfter(wakeTime)) wakeDate.minusDays(1) else wakeDate
        val bedMillis = bedDate.atTime(bedTime).atZone(zoneId).toInstant().toEpochMilli()
        val wakeMillis = wakeDate.atTime(wakeTime).atZone(zoneId).toInstant().toEpochMilli()
        val durationMin = ((wakeMillis - bedMillis) / 60_000L).toInt().coerceAtLeast(1)

        val qualityRegex = Regex("""(?:质量|评分|打分)\s*([1-5])\s*分?""")
        val quality = qualityRegex.find(text)?.groupValues?.get(1)?.toIntOrNull()
            ?: if (durationMin >= 450) 4 else 3

        return ParsedVoiceIntent.CreateSleepRecord(
            bedTimeMillis = bedMillis,
            wakeTimeMillis = wakeMillis,
            qualityScore = quality,
            note = text,
            summaryTitle = "记录睡眠 · ${Formatters.formatDurationMinutes(durationMin)}",
            summaryDetail = "${Formatters.formatTimeOnly(bedMillis)} 入睡 → ${Formatters.formatTimeOnly(wakeMillis)} 起床 · 评分 $quality/5"
        )
    }

    private fun tryParseFinance(text: String): ParsedVoiceIntent.CreateTransaction? {
        val expenseSignals = listOf("花", "消费", "买了", "买", "支出", "付了", "支付", "扣了", "花了", "记一笔", "记账")
        val incomeSignals = listOf("收入", "工资", "报销", "到账", "进账", "赚了", "收款", "发了")
        val hasIncome = incomeSignals.any { text.contains(it) }
        val hasExpense = expenseSignals.any { text.contains(it) }
        if (!hasIncome && !hasExpense) return null

        val amountRegex = Regex("""(?:¥|￥)?\s*(\d+(?:\.\d{1,2})?)\s*(?:元|块|rmb|RMB)?""")
        val amountMatch = amountRegex.findAll(text).firstOrNull { m ->
            val start = m.range.first
            val end = m.range.last
            val suffix = text.substring((end + 1).coerceAtMost(text.length)).take(2)
            // Skip time tokens like "8点30分"
            !suffix.startsWith("点") && !suffix.startsWith("分") && !suffix.startsWith("月") && !suffix.startsWith("日")
        } ?: return null

        val amountYuan = amountMatch.groupValues[1].toDoubleOrNull() ?: return null
        if (amountYuan <= 0.0) return null
        val amountCents = (amountYuan * 100.0).roundToLong()

        val type = if (hasIncome) TransactionType.INCOME else TransactionType.EXPENSE
        val accountHint = when {
            text.contains("微信") -> "微信"
            text.contains("支付宝") -> "支付宝"
            text.contains("储蓄卡") || text.contains("银行卡") || text.contains("工资卡") -> "储蓄"
            text.contains("现金") -> "现金"
            else -> null
        }

        val category = inferFinanceCategory(text, type)
        val sign = if (type == TransactionType.INCOME) "+" else "-"
        val acctDesc = accountHint?.let { " · 账户：$it" } ?: " · 默认账户"

        return ParsedVoiceIntent.CreateTransaction(
            type = type,
            amountCents = amountCents,
            category = category,
            accountHint = accountHint,
            note = text,
            summaryTitle = "${type.label} $sign${Formatters.formatCurrency(amountCents)} · $category",
            summaryDetail = "备注：$text$acctDesc"
        )
    }

    private fun inferFinanceCategory(text: String, type: TransactionType): String {
        if (type == TransactionType.INCOME) {
            return when {
                text.contains("工资") || text.contains("薪资") -> "工资"
                text.contains("报销") -> "报销"
                text.contains("理财") || text.contains("分红") -> "理财"
                else -> "其他收入"
            }
        }
        return when {
            listOf("饭", "餐", "咖啡", "奶茶", "外卖", "吃", "零食", "水果").any { text.contains(it) } -> "餐饮"
            listOf("地铁", "打车", "滴滴", "公交", "高铁", "加油", "停车").any { text.contains(it) } -> "交通"
            listOf("房租", "水电", "物业", "话费", "宽带").any { text.contains(it) } -> "居住"
            listOf("电影", "游戏", "会员", "KTV", "演出").any { text.contains(it) } -> "娱乐"
            listOf("药", "医院", "看病", "体检").any { text.contains(it) } -> "医疗"
            listOf("书", "课", "学习", "培训").any { text.contains(it) } -> "学习"
            listOf("买", "淘宝", "京东", "衣服", "日用").any { text.contains(it) } -> "购物"
            else -> "日常"
        }
    }

    private fun tryParseTodo(
        text: String,
        now: LocalDateTime,
        zoneId: ZoneId
    ): ParsedVoiceIntent.CreateTodo? {
        val hasTodoSignal = listOf("提醒", "待办", "任务", "记得", "闹钟", "点", "分钟后", "小时后", "明天", "后天", "今晚")
            .any { text.contains(it) }
        if (!hasTodoSignal) return null

        val repeatRule = when {
            text.contains("每天") || text.contains("每日") -> RepeatRule.DAILY
            text.contains("工作日") -> RepeatRule.WEEKDAYS
            text.contains("每周") -> RepeatRule.WEEKLY
            else -> RepeatRule.NONE
        }

        val remindAt = parseExactReminderTime(text, now, zoneId)
        val priority = if (text.contains("重要") || text.contains("紧急") || text.contains("务必")) {
            TodoPriority.HIGH
        } else {
            TodoPriority.NORMAL
        }

        val cleanedTitle = text
            .replace(Regex("""^(请帮我|帮我|请)?"""), "")
            .replace(Regex("""(每天|每日|工作日|每周)"""), "")
            .replace(Regex("""(\d+)\s*(分钟|小时)后"""), "")
            .replace(Regex("""(\d{1,2}月\d{1,2}[日号]|今天|明天|后天|大后天|今晚|明早)"""), "")
            .replace(Regex("""(早上|上午|中午|下午|晚上|傍晚|凌晨)"""), "")
            .replace(Regex("""\d{1,2}\s*(?:点|:|：)\s*(?:\d{1,2}|半)?\s*分?"""), "")
            .replace(Regex("""(提醒我|提醒|定个闹钟|设个提醒|加个待办|记个待办|创建任务|新增待办|添加待办|创建待办|记得)"""), "")
            .replace(Regex("""^[，,。：:\s]+"""), "")
            .trim()
            .ifBlank { text }

        val timeText = remindAt?.let { "精确提醒：${Formatters.formatDateTime(it)}" } ?: "无定时提醒"
        val repeatText = if (repeatRule == RepeatRule.NONE) "" else " · ${repeatRule.label}"

        return ParsedVoiceIntent.CreateTodo(
            title = cleanedTitle,
            notes = if (cleanedTitle != text) "原始语音：$text" else "",
            remindAtMillis = remindAt,
            repeatRule = repeatRule,
            priority = priority,
            category = "日程",
            summaryTitle = "创建待办 · $cleanedTitle",
            summaryDetail = "$timeText$repeatText"
        )
    }

    fun parseExactReminderTime(
        text: String,
        now: LocalDateTime = LocalDateTime.now(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long? {
        // Relative offset: "15分钟后" / "2小时后"
        Regex("""(\d+)\s*分钟后""").find(text)?.let { m ->
            val mins = m.groupValues[1].toLongOrNull() ?: return@let
            return now.plusMinutes(mins).withSecond(0).withNano(0).atZone(zoneId).toInstant().toEpochMilli()
        }
        Regex("""(\d+)\s*(?:个)?小时后""").find(text)?.let { m ->
            val hrs = m.groupValues[1].toLongOrNull() ?: return@let
            return now.plusHours(hrs).withSecond(0).withNano(0).atZone(zoneId).toInstant().toEpochMilli()
        }

        // Date part
        var date: LocalDate = now.toLocalDate()
        var explicitDate = false
        val mdMatch = Regex("""(\d{1,2})月(\d{1,2})[日号]""").find(text)
        when {
            mdMatch != null -> {
                val month = mdMatch.groupValues[1].toInt().coerceIn(1, 12)
                val day = mdMatch.groupValues[2].toInt().coerceIn(1, 31)
                date = runCatching { LocalDate.of(now.year, month, day) }
                    .getOrElse { now.toLocalDate() }
                if (date.isBefore(now.toLocalDate())) {
                    date = date.plusYears(1)
                }
                explicitDate = true
            }
            text.contains("大后天") -> { date = now.toLocalDate().plusDays(3); explicitDate = true }
            text.contains("后天") -> { date = now.toLocalDate().plusDays(2); explicitDate = true }
            text.contains("明天") || text.contains("明早") -> { date = now.toLocalDate().plusDays(1); explicitDate = true }
            text.contains("今天") || text.contains("今晚") -> { date = now.toLocalDate(); explicitDate = true }
        }

        // Clock time part: "8点30分" / "20:15" / "9点半" / "9点"
        val clockMatch = Regex("""(\d{1,2})\s*(?:点|:|：)\s*(\d{1,2}|半)?\s*分?""").find(text)
        if (clockMatch == null) {
            return if (explicitDate) {
                val defaultHour = when {
                    text.contains("今晚") || text.contains("晚上") -> 20
                    text.contains("下午") -> 15
                    text.contains("中午") -> 12
                    else -> 9
                }
                date.atTime(defaultHour, 0).atZone(zoneId).toInstant().toEpochMilli()
            } else {
                null
            }
        }

        var hour = clockMatch.groupValues[1].toInt().coerceIn(0, 23)
        val minRaw = clockMatch.groupValues[2]
        val minute = when {
            minRaw == "半" -> 30
            minRaw.isNotEmpty() -> minRaw.toInt().coerceIn(0, 59)
            else -> 0
        }

        val isPmContext = text.contains("下午") || text.contains("晚上") || text.contains("今晚") || text.contains("傍晚")
        if (isPmContext && hour in 1..11) {
            hour += 12
        } else if (text.contains("中午") && hour in 1..4) {
            hour += 12
        }

        var target = date.atTime(hour, minute)
        if (!explicitDate && !target.isAfter(now)) {
            target = target.plusDays(1)
        }
        return target.atZone(zoneId).toInstant().toEpochMilli()
    }
}
