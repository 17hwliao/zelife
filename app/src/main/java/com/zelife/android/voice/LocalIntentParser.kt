package com.zelife.android.voice

import com.zelife.android.data.model.Formatters
import com.zelife.android.data.model.RepeatRule
import com.zelife.android.data.model.TodoPriority
import com.zelife.android.data.model.TransactionType
import com.zelife.android.data.model.VaultCategory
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

    fun parse(
        rawText: String,
        now: LocalDateTime = LocalDateTime.now(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): ParsedVoiceIntent {
        val normalized = ChineseSpeechNormalizer.normalize(rawText)
        val text = normalized.trim()
        if (text.isBlank()) {
            return ParsedVoiceIntent.Unrecognized(text, "请输入或说出想要记录的内容")
        }

        tryParseVault(text)?.let { return it }
        tryParseSleep(text, now, zoneId)?.let { return it }
        tryParseFinance(text)?.let { return it }
        tryParseTodo(text, now, zoneId)?.let { return it }

        return ParsedVoiceIntent.Unrecognized(
            rawText = text,
            suggestion = "试试说：“明天早上八点半提醒我开会”、“午饭花了三十八块五用支付宝”、“保存GitHub账号tom密码Abc#1234”或“昨晚十一点二十睡到今早七点十分”"
        )
    }

    private fun tryParseVault(text: String): ParsedVoiceIntent.CreateVaultEntry? {
        if (!text.contains("密码")) return null
        val passRegex = Regex("""密码(?:是|为|:|：|\s)*([^\s，。,;；]+)""")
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
            .replace(Regex("""(提醒我|提醒|定个闹钟|设个提醒|加个待办|记个待办|创建任务|记得)"""), "")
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
