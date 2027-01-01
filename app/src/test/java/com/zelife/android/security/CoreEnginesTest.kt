package com.zelife.android.security

import com.zelife.android.data.db.LifeButlerDatabase
import com.zelife.android.data.db.LifeRepository
import com.zelife.android.data.model.*
import com.zelife.android.reminder.ReminderScheduleCalculator
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class CoreEnginesTest {

    @Test
    fun aesGcmEncryptDecryptAndRandomizedIv() {
        val crypto = InMemoryAesGcmCrypto()
        val plain = "MySuperSecret#Pass2026!中文"
        val enc1 = crypto.encrypt(plain)
        val enc2 = crypto.encrypt(plain)

        assertNotEquals(plain, enc1)
        assertNotEquals("Same plaintext must produce different ciphertexts due to random IV", enc1, enc2)
        assertEquals(plain, crypto.decrypt(enc1))
        assertEquals(plain, crypto.decrypt(enc2))
    }

    @Test(expected = Exception::class)
    fun aesGcmRejectsTamperedCiphertext() {
        val crypto = InMemoryAesGcmCrypto()
        val enc = crypto.encrypt("bank-pin-9988")
        val parts = enc.split(":")
        val tampered = "${parts[0]}:${parts[1]}:${parts[2].reversed()}"
        crypto.decrypt(tampered)
    }

    @Test
    fun passwordGeneratorHonorsLengthAndStrength() {
        val generated = PasswordGenerator.generate(length = 18, useUpper = true, useDigits = true, useSymbols = true)
        assertEquals(18, generated.length)
        assertEquals("强", PasswordGenerator.strengthLabel(generated))
    }

    @Test
    fun weekdayRepeatSkipsWeekend() {
        val zone = ZoneId.of("Asia/Shanghai")
        // 2026-12-11 is Friday
        val friday = LocalDateTime.of(2026, 12, 11, 9, 0).atZone(zone).toInstant().toEpochMilli()
        val next = ReminderScheduleCalculator.nextTriggerMillis(friday, RepeatRule.WEEKDAYS, friday, zone)
        assertNotNull(next)
        val nextDt = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(next!!), zone)
        assertEquals(LocalDateTime.of(2026, 12, 14, 9, 0), nextDt)
    }

    @Test
    fun financeAndSleepSummariesComputeAccurately() {
        val zone = ZoneId.of("Asia/Shanghai")
        val nowDate = LocalDate.of(2026, 12, 7)
        val accounts = listOf(
            FinanceAccount(1, "微信", AccountType.WECHAT, 100_000L),
            FinanceAccount(2, "支付宝", AccountType.ALIPAY, 250_000L)
        )
        val txTime = nowDate.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        val txs = listOf(
            FinanceTransaction(1, TransactionType.EXPENSE, 5_000L, "餐饮", 1, null, "", txTime),
            FinanceTransaction(2, TransactionType.EXPENSE, 12_000L, "购物", 2, null, "", txTime),
            FinanceTransaction(3, TransactionType.INCOME, 80_000L, "工资", 2, null, "", txTime)
        )
        val fin = LifeRepository.computeMonthlyFinance(accounts, txs, 200_000L, nowDate, zone)
        assertEquals(350_000L, fin.totalAssetsCents)
        assertEquals(17_000L, fin.monthExpenseCents)
        assertEquals(80_000L, fin.monthIncomeCents)
        assertEquals("购物", fin.categoryExpenseCents.first().first)

        val bed = nowDate.minusDays(1).atTime(23, 0).atZone(zone).toInstant().toEpochMilli()
        val wake = nowDate.atTime(7, 0).atZone(zone).toInstant().toEpochMilli()
        val sleep = LifeRepository.computeSleepSummary(listOf(SleepRecord(1, bed, wake, 5)), 450)
        assertEquals(480, sleep.averageMinutes)
        assertEquals(1, sleep.goalReachedCount)
    }

    @Test
    fun yuanToCentsAvoidsFloatingPointTruncation() {
        assertEquals(1999L, Formatters.yuanToCents(19.99))
        assertEquals(3855L, Formatters.yuanToCents(38.55))
        assertEquals(1L, Formatters.yuanToCents(0.01))
        assertEquals(-1234L, Formatters.yuanToCents(-12.34))
        assertEquals("¥19.99", Formatters.formatCurrency(Formatters.yuanToCents(19.99)))
    }

    @Test
    fun initialDatabaseSeedAccountsHaveZeroBalanceAndNoMockAssets() {
        val seeds = LifeButlerDatabase.DEFAULT_SEED_ACCOUNTS
        assertEquals(4, seeds.size)
        assertEquals(listOf("微信零钱", "支付宝", "储蓄卡", "现金"), seeds.map { it.name })
        assertTrue("Every starter account must start at zero balance", seeds.all { it.balanceCents == 0L })
        val summary = LifeRepository.computeMonthlyFinance(seeds, emptyList(), 350_000L)
        assertEquals(0L, summary.totalAssetsCents)
        assertEquals(0L, summary.monthExpenseCents)
        assertEquals(0L, summary.monthIncomeCents)
    }
}
