package com.lifebutler.android.voice

import com.lifebutler.android.data.model.RepeatRule
import com.lifebutler.android.data.model.TransactionType
import com.lifebutler.android.data.model.VaultCategory
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

class LocalIntentParserTest {

    private val zone = ZoneId.of("Asia/Shanghai")
    private val fixedNow = LocalDateTime.of(2026, 12, 7, 10, 0)

    @Test
    fun parsesExactMinuteTodoReminder() {
        val res = LocalIntentParser.parse("明天早上8点30分提醒我开产品评审会", fixedNow, zone)
        assertTrue(res is ParsedVoiceIntent.CreateTodo)
        val todo = res as ParsedVoiceIntent.CreateTodo
        assertEquals("开产品评审会", todo.title)
        assertNotNull(todo.remindAtMillis)
        val dt = LocalDateTime.ofInstant(Instant.ofEpochMilli(todo.remindAtMillis!!), zone)
        assertEquals(LocalDateTime.of(2026, 12, 8, 8, 30), dt)
    }

    @Test
    fun parsesRelativeMinuteReminderAndRepeatRule() {
        val res = LocalIntentParser.parse("15分钟后提醒我喝水", fixedNow, zone) as ParsedVoiceIntent.CreateTodo
        val dt = LocalDateTime.ofInstant(Instant.ofEpochMilli(res.remindAtMillis!!), zone)
        assertEquals(LocalDateTime.of(2026, 12, 7, 10, 15), dt)

        val repeatRes = LocalIntentParser.parse("工作日晚上8点半提醒我复盘", fixedNow, zone) as ParsedVoiceIntent.CreateTodo
        assertEquals(RepeatRule.WEEKDAYS, repeatRes.repeatRule)
        val dt2 = LocalDateTime.ofInstant(Instant.ofEpochMilli(repeatRes.remindAtMillis!!), zone)
        assertEquals(20, dt2.hour)
        assertEquals(30, dt2.minute)
    }

    @Test
    fun parsesExpenseAndIncomeTransactions() {
        val expense = LocalIntentParser.parse("刚才午饭花了38.5元用支付宝", fixedNow, zone)
        assertTrue(expense is ParsedVoiceIntent.CreateTransaction)
        expense as ParsedVoiceIntent.CreateTransaction
        assertEquals(TransactionType.EXPENSE, expense.type)
        assertEquals(3850L, expense.amountCents)
        assertEquals("餐饮", expense.category)
        assertEquals("支付宝", expense.accountHint)

        val income = LocalIntentParser.parse("今天工资到账12500元", fixedNow, zone) as ParsedVoiceIntent.CreateTransaction
        assertEquals(TransactionType.INCOME, income.type)
        assertEquals(1250000L, income.amountCents)
        assertEquals("工资", income.category)
    }

    @Test
    fun parsesVaultPasswordCommand() {
        val res = LocalIntentParser.parse("保存GitHub账号17hwliao密码Life#2026", fixedNow, zone)
        assertTrue(res is ParsedVoiceIntent.CreateVaultEntry)
        res as ParsedVoiceIntent.CreateVaultEntry
        assertEquals("GitHub", res.serviceName)
        assertEquals("17hwliao", res.username)
        assertEquals("Life#2026", res.passwordPlain)
        assertEquals(VaultCategory.WORK, res.category)
    }

    @Test
    fun parsesCrossMidnightSleepRecord() {
        val res = LocalIntentParser.parse("昨晚23点20睡到今早7点10分质量4分", fixedNow, zone)
        assertTrue(res is ParsedVoiceIntent.CreateSleepRecord)
        res as ParsedVoiceIntent.CreateSleepRecord
        assertEquals(4, res.qualityScore)
        val durationMinutes = (res.wakeTimeMillis - res.bedTimeMillis) / 60_000L
        assertEquals(470L, durationMinutes) // 7h 50m
    }

    @Test
    fun decodesCloudLlmJsonPayload() {
        val provider = OpenAiCompatibleIntentProvider()
        val json = JSONObject(
            """{"action":"finance","type":"EXPENSE","amount_yuan":42.5,"category":"餐饮","account_hint":"微信","note":"牛肉面"}"""
        )
        val parsed = provider.decodeJsonToIntent(json, "牛肉面42.5", zone) as ParsedVoiceIntent.CreateTransaction
        assertEquals(4250L, parsed.amountCents)
        assertEquals("微信", parsed.accountHint)
        assertEquals("餐饮", parsed.category)
    }
}
