package com.zelife.android.analytics

import com.zelife.android.data.model.*
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class AnalyticsEnginesTest {

    private val zone = ZoneId.of("Asia/Shanghai")
    private val today = LocalDate.of(2026, 12, 15)

    private fun at(date: LocalDate, hour: Int, minute: Int = 0): Long =
        date.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()

    // region FinanceAnalyticsEngine
    @Test
    fun financeAnalyticsHandlesEmptyAndZeroBudgetSafely() {
        val report = FinanceAnalyticsEngine.analyze(
            transactions = emptyList(),
            monthlyBudgetCents = 0L,
            period = FinancePeriod.THIS_MONTH,
            today = today,
            zoneId = zone
        )
        assertEquals(0L, report.totalExpenseCents)
        assertEquals(0L, report.totalIncomeCents)
        assertEquals(0L, report.netCashflowCents)
        assertEquals(0f, report.savingsRate, 0.0001f)
        assertNull(report.expenseMomDeltaRatio)
        assertEquals(0L, report.dailyAverageExpenseCents)
        assertEquals(0L, report.projectedMonthEndExpenseCents)
        assertEquals(0L, report.safeDailyAllowanceCents)
        assertEquals(0f, report.budgetUsageRatio, 0.0001f)
        assertTrue(report.categoryBreakdown.isEmpty())
        assertTrue(report.alerts.isEmpty())
    }

    @Test
    fun financeAnalyticsComputesMomProjectionAllowanceAndAlerts() {
        val txs = listOf(
            // Current month expenses & income
            FinanceTransaction(1, TransactionType.EXPENSE, 120_000L, "餐饮", 1, null, "大餐", at(LocalDate.of(2026, 12, 2), 12)),
            FinanceTransaction(2, TransactionType.EXPENSE, 80_000L, "餐饮", 1, null, "聚餐", at(LocalDate.of(2026, 12, 10), 19)),
            FinanceTransaction(3, TransactionType.EXPENSE, 40_000L, "交通", 1, null, "高铁", at(LocalDate.of(2026, 12, 12), 8)),
            FinanceTransaction(4, TransactionType.INCOME, 500_000L, "工资", 2, null, "月薪", at(LocalDate.of(2026, 12, 5), 10)),
            // Transfer must NOT count toward expense or income
            FinanceTransaction(5, TransactionType.TRANSFER, 300_000L, "转账", 2, 1, "卡转微信", at(LocalDate.of(2026, 12, 6), 11)),
            // Previous month elapsed window (Nov 1..Nov 15): 120_000 expense -> current 240_000 = +100% MoM
            FinanceTransaction(6, TransactionType.EXPENSE, 120_000L, "餐饮", 1, null, "上月餐饮", at(LocalDate.of(2026, 11, 5), 12)),
            // Previous month AFTER Nov 15 should be excluded from elapsed-day MoM comparison
            FinanceTransaction(7, TransactionType.EXPENSE, 90_000L, "购物", 1, null, "上月下旬", at(LocalDate.of(2026, 11, 25), 14))
        )

        val report = FinanceAnalyticsEngine.analyze(
            transactions = txs,
            monthlyBudgetCents = 300_000L,
            period = FinancePeriod.THIS_MONTH,
            today = today,
            zoneId = zone
        )

        assertEquals(240_000L, report.totalExpenseCents)
        assertEquals(500_000L, report.totalIncomeCents)
        assertEquals(260_000L, report.netCashflowCents)
        assertEquals(0.52f, report.savingsRate, 0.001f)
        assertEquals(120_000L, report.previousExpenseCents)
        assertNotNull(report.expenseMomDeltaRatio)
        assertEquals(1.0f, report.expenseMomDeltaRatio!!, 0.001f)
        // Projected month-end: 240_000 * 31 / 15 = 496_000
        assertEquals(496_000L, report.projectedMonthEndExpenseCents)
        // Remaining budget 60_000 across 17 days (Dec 15..31) = 3529
        assertEquals(60_000L / 17L, report.safeDailyAllowanceCents)
        assertEquals(0.8f, report.budgetUsageRatio, 0.001f)
        assertEquals("餐饮", report.categoryBreakdown.first().category)
        assertTrue(report.alerts.any { it.contains("预计超支") })
        assertTrue(report.alerts.any { it.contains("餐饮占比达") })
        assertTrue(report.alerts.any { it.contains("大额单笔支出") })
    }

    @Test
    fun financeAnalyticsSupportsAllPeriodsAndHighFrequencyAlert() {
        val highFreqDay = LocalDate.of(2026, 12, 14)
        val txs = (1..5).map { idx ->
            FinanceTransaction(idx.toLong(), TransactionType.EXPENSE, 1_500L, "咖啡", 1, null, "第${idx}杯", at(highFreqDay, 9 + idx))
        } + FinanceTransaction(99L, TransactionType.EXPENSE, 10_000L, "学习", 1, null, "上月购书", at(LocalDate.of(2026, 11, 20), 10))

        val week = FinanceAnalyticsEngine.analyze(txs, 200_000L, FinancePeriod.THIS_WEEK, today, zone)
        assertEquals(7_500L, week.totalExpenseCents)
        assertTrue(week.alerts.any { it.contains("单日高频消费 5 笔") })

        val last30 = FinanceAnalyticsEngine.analyze(txs, 200_000L, FinancePeriod.LAST_30_DAYS, today, zone)
        assertEquals(17_500L, last30.totalExpenseCents)
        assertEquals(30, last30.dailySeries.size)

        val all = FinanceAnalyticsEngine.analyze(txs, 200_000L, FinancePeriod.ALL, today, zone)
        assertEquals(17_500L, all.totalExpenseCents)
        assertNull(all.expenseMomDeltaRatio)
    }
    // endregion

    // region SleepAnalyticsEngine
    @Test
    fun sleepAnalyticsHandlesEmptyRecordsSafely() {
        val report = SleepAnalyticsEngine.analyze(
            records = emptyList(),
            config = SleepScheduleConfig(targetMinutes = 450, bedtimeGoalMinutes = 1380, wakeGoalMinutes = 420),
            windowDays = 7,
            today = today,
            zoneId = zone
        )
        assertEquals(0, report.sampleCount)
        assertEquals(0, report.averageDurationMinutes)
        assertEquals(0, report.sleepDebtMinutes)
        assertEquals(0, report.sleepScore)
        assertEquals("--:--", report.averageBedtimeClock)
        assertEquals("--:--", report.averageWakeClock)
        assertNull(report.trendDeltaMinutes)
        assertTrue(report.insights.isNotEmpty())
    }

    @Test
    fun sleepAnalyticsComputesCrossMidnightCircularBedtimeCorrectly() {
        // Night 1: 23:40 -> 07:10 (450m); Night 2: 00:20 -> 07:50 (450m)
        // Arithmetic average would wrongly yield 12:00; noon-offset circular mean yields 00:00 with stdDev 20 min!
        val records = listOf(
            SleepRecord(1, at(LocalDate.of(2026, 12, 13), 23, 40), at(LocalDate.of(2026, 12, 14), 7, 10), 4),
            SleepRecord(2, at(LocalDate.of(2026, 12, 15), 0, 20), at(LocalDate.of(2026, 12, 15), 7, 50), 5)
        )
        val report = SleepAnalyticsEngine.analyze(
            records = records,
            config = SleepScheduleConfig(targetMinutes = 450, bedtimeGoalMinutes = 1380, wakeGoalMinutes = 420),
            windowDays = 7,
            today = today,
            zoneId = zone
        )
        assertEquals(2, report.sampleCount)
        assertEquals(450, report.averageDurationMinutes)
        assertEquals(0, report.sleepDebtMinutes)
        assertEquals(2, report.goalReachedCount)
        assertEquals("00:00", report.averageBedtimeClock)
        assertEquals("07:30", report.averageWakeClock)
        assertEquals(20, report.bedtimeStdDevMinutes)
        assertEquals(2, report.lateNightCount)
        assertTrue(report.sleepScore in 80..100)
    }

    @Test
    fun sleepAnalyticsComputesDebtTrendAndMultiWindows() {
        // Current 7d: 360 min/night (debt = +90*2 = 180)
        // Previous 7d: 480 min/night -> trend = 360 - 480 = -120 min
        val records = listOf(
            SleepRecord(1, at(LocalDate.of(2026, 12, 14), 1, 0), at(LocalDate.of(2026, 12, 14), 7, 0), 3),
            SleepRecord(2, at(LocalDate.of(2026, 12, 15), 1, 0), at(LocalDate.of(2026, 12, 15), 7, 0), 3),
            SleepRecord(3, at(LocalDate.of(2026, 12, 5), 23, 0), at(LocalDate.of(2026, 12, 6), 7, 0), 5)
        )
        val report7 = SleepAnalyticsEngine.analyze(records, SleepScheduleConfig(450, 1380, 420), 7, today, zone)
        assertEquals(2, report7.sampleCount)
        assertEquals(360, report7.averageDurationMinutes)
        assertEquals(180, report7.sleepDebtMinutes)
        assertEquals(-120, report7.trendDeltaMinutes)

        val report14 = SleepAnalyticsEngine.analyze(records, SleepScheduleConfig(450, 1380, 420), 14, today, zone)
        assertEquals(3, report14.sampleCount)
        assertEquals(400, report14.averageDurationMinutes)

        val report30 = SleepAnalyticsEngine.analyze(records, SleepScheduleConfig(450, 1380, 420), 30, today, zone)
        assertEquals(3, report30.sampleCount)
    }
    // endregion

    // region CustomTrackerAnalyticsEngine
    @Test
    fun customTrackerAnalyticsComputesIntervalsStreaksAndDeltas() {
        val tracker = CustomTracker(
            id = 10L,
            name = "晨跑",
            description = "记录每周有氧耐力训练",
            mode = TrackerMode.VALUE,
            unit = "公里",
            targetPerWeek = 4,
            voiceKeywords = "跑步,慢跑",
            allowAgentAnalysis = true
        )
        val entries = listOf(
            // Previous 7 days (Dec 2..8): 1 entry
            CustomTrackerEntry(1, 10L, "2026-12-05", count = 1, numericValue = 5.0),
            // Current 7 days (Dec 9..15): Dec 13, 14, 15 (3-day active streak!)
            CustomTrackerEntry(2, 10L, "2026-12-13", count = 1, numericValue = 4.5),
            CustomTrackerEntry(3, 10L, "2026-12-14", count = 1, numericValue = 6.0),
            CustomTrackerEntry(4, 10L, "2026-12-15", count = 2, numericValue = 5.5)
        )

        val report = CustomTrackerAnalyticsEngine.analyze(tracker, entries, today)
        assertEquals(4, report.totalEntries)
        assertEquals(5, report.totalCount)
        assertEquals(21.0, report.totalValue!!, 0.001)
        assertEquals(4, report.activeDays)
        assertEquals(4, report.recent7DaysCount)
        assertEquals(1, report.previous7DaysCount)
        assertEquals(3, report.currentStreakDays)
        assertEquals(3, report.longestStreakDays)
        // Dec 5 -> Dec 15 = 10 days across 3 gaps -> 3.333...
        assertEquals(10.0 / 3.0, report.averageIntervalDays!!, 0.001)
        assertEquals("2026-12-15", report.lastOccurredDate)
        assertEquals(30, report.dailyTimeline.size)
        assertEquals("2026-11-16", report.dailyTimeline.first().date)
        assertEquals("2026-12-15", report.dailyTimeline.last().date)
    }

    @Test
    fun customTrackerAnalyticsHandlesEmptyEntriesSafely() {
        val tracker = CustomTracker(id = 1L, name = "冥想", description = "静心练习")
        val report = CustomTrackerAnalyticsEngine.analyze(tracker, emptyList(), today)
        assertEquals(0, report.totalCount)
        assertEquals(0, report.activeDays)
        assertEquals(0, report.currentStreakDays)
        assertEquals(0, report.longestStreakDays)
        assertNull(report.averageIntervalDays)
        assertNull(report.lastOccurredDate)
        assertEquals(30, report.dailyTimeline.size)
    }
    // endregion

    // region LifeAgentAnalyzer
    @Test
    fun agentAnalyzerBlocksCloudWhenTrackerOptedOutAndNeverLeaksSecrets() = runBlocking {
        val privateTracker = CustomTracker(
            id = 20L,
            name = "私密习惯",
            description = "仅本地查看，不发送云端",
            mode = TrackerMode.COUNT,
            unit = "次",
            allowAgentAnalysis = false
        )
        val entries = listOf(CustomTrackerEntry(1, 20L, "2026-12-15", count = 2, note = "本地备注"))
        val trackerReport = CustomTrackerAnalyticsEngine.analyze(privateTracker, entries, today)
        val input = AnalysisInput(
            finance = FinanceAnalyticsEngine.analyze(emptyList(), 300_000L, today = today, zoneId = zone),
            sleep = SleepAnalyticsEngine.analyze(emptyList(), today = today, zoneId = zone),
            trackers = listOf(trackerReport),
            entries = entries
        )

        var cloudCalled = false
        val analyzer = LifeAgentAnalyzer { _, _, _ ->
            cloudCalled = true
            "不应该被调用"
        }

        val config = VoiceApiConfig(enabled = true, apiKey = "sk-super-secret-key", baseUrl = "https://example.com/v1")
        val result = analyzer.analyze(AnalysisScope.CUSTOM_TRACKER, input, config, targetId = 20L)

        assertFalse("Cloud API must NOT be called when allowAgentAnalysis is false", cloudCalled)
        assertEquals("本地分析", result.sourceEngine)
        assertTrue(result.reportMarkdown.contains("该表已关闭 Agent 分析授权"))
        assertTrue(result.payloadJson.contains("该表已关闭 Agent 分析授权"))
        assertFalse(result.payloadJson.contains("sk-super-secret-key"))
    }

    @Test
    fun agentAnalyzerBuildsTransparentPayloadAndMasksApiKeyOnCloudSuccess() = runBlocking {
        val tracker = CustomTracker(
            id = 30L,
            name = "阅读",
            description = "追踪每日阅读页数，希望分析工作日与周末差异",
            mode = TrackerMode.VALUE,
            unit = "页",
            targetPerWeek = 5,
            allowAgentAnalysis = true
        )
        val entries = listOf(
            CustomTrackerEntry(1, 30L, "2026-12-14", count = 1, numericValue = 35.0, note = "晚间阅读"),
            CustomTrackerEntry(2, 30L, "2026-12-15", count = 1, numericValue = 42.0, note = "通勤阅读")
        )
        val trackerReport = CustomTrackerAnalyticsEngine.analyze(tracker, entries, today)
        val input = AnalysisInput(
            finance = FinanceAnalyticsEngine.analyze(emptyList(), 300_000L, today = today, zoneId = zone),
            sleep = SleepAnalyticsEngine.analyze(emptyList(), today = today, zoneId = zone),
            trackers = listOf(trackerReport),
            entries = entries
        )

        val analyzer = LifeAgentAnalyzer { _, _, payload ->
            val obj = JSONObject(payload)
            assertEquals("阅读", obj.getString("tracker_name"))
            assertEquals("追踪每日阅读页数，希望分析工作日与周末差异", obj.getString("tracker_description"))
            assertEquals("页", obj.getString("unit"))
            assertEquals(2, obj.getJSONArray("records").length())
            "## 云端洞察\n阅读节奏稳健（调试回显 sk-secret-1234）"
        }

        val config = VoiceApiConfig(enabled = true, apiKey = "sk-secret-1234", baseUrl = "https://example.com/v1")
        val preview = analyzer.buildTransparentPayloadPreview(AnalysisScope.CUSTOM_TRACKER, input, 30L)
        assertTrue(preview.contains("tracker_description"))
        assertTrue(preview.contains("2026-12-14"))

        val result = analyzer.analyze(AnalysisScope.CUSTOM_TRACKER, input, config, targetId = 30L)
        assertEquals("云端 Agent", result.sourceEngine)
        assertTrue(result.reportMarkdown.contains("阅读节奏稳健"))
        assertFalse("API key must be masked in response", result.reportMarkdown.contains("sk-secret-1234"))
    }

    @Test
    fun agentAnalyzerFallsBackToLocalWhenCloudFails() = runBlocking {
        val input = AnalysisInput(
            finance = FinanceAnalyticsEngine.analyze(emptyList(), 300_000L, today = today, zoneId = zone),
            sleep = SleepAnalyticsEngine.analyze(emptyList(), today = today, zoneId = zone),
            trackers = emptyList(),
            entries = emptyList()
        )
        val analyzer = LifeAgentAnalyzer { _, _, _ -> throw RuntimeException("network timeout") }
        val config = VoiceApiConfig(enabled = true, apiKey = "sk-test", baseUrl = "https://example.com/v1")

        val result = analyzer.analyze(AnalysisScope.LIFE_OVERVIEW, input, config)
        assertEquals("本地分析", result.sourceEngine)
        assertTrue(result.reportMarkdown.contains("云端暂不可用"))
        assertTrue(result.reportMarkdown.contains("收支"))
        assertTrue(result.reportMarkdown.contains("睡眠"))
    }

    @Test
    fun agentAnalyzerFinanceAndSleepPreviewExcludeVaultAndPrivateTrackers() = runBlocking {
        val publicTracker = CustomTracker(1L, "拉伸", "拉伸打卡", allowAgentAnalysis = true)
        val privateTracker = CustomTracker(2L, "私密表", "不可外发", allowAgentAnalysis = false)
        val input = AnalysisInput(
            finance = FinanceAnalyticsEngine.analyze(emptyList(), 200_000L, today = today, zoneId = zone),
            sleep = SleepAnalyticsEngine.analyze(emptyList(), today = today, zoneId = zone),
            trackers = listOf(
                CustomTrackerAnalyticsEngine.analyze(publicTracker, emptyList(), today),
                CustomTrackerAnalyticsEngine.analyze(privateTracker, emptyList(), today)
            ),
            entries = emptyList()
        )
        val analyzer = LifeAgentAnalyzer()

        val finPreview = analyzer.buildTransparentPayloadPreview(AnalysisScope.FINANCE, input)
        assertTrue(finPreview.contains("finance"))
        assertFalse(finPreview.contains("sleep"))

        val sleepPreview = analyzer.buildTransparentPayloadPreview(AnalysisScope.SLEEP, input)
        assertTrue(sleepPreview.contains("sleep"))
        assertFalse(sleepPreview.contains("finance"))

        val overviewPreview = analyzer.buildTransparentPayloadPreview(AnalysisScope.LIFE_OVERVIEW, input)
        assertTrue(overviewPreview.contains("拉伸"))
        assertFalse("Opted-out tracker must not appear in LIFE_OVERVIEW payload", overviewPreview.contains("私密表"))
    }

    @Test
    fun customTrackerStreakResetsWhenLastActivityIsNotToday() {
        val tracker = CustomTracker(id = 5L, name = "练琴", description = "练习吉他")
        val entries = listOf(
            CustomTrackerEntry(1, 5L, "2026-12-10", count = 1),
            CustomTrackerEntry(2, 5L, "2026-12-11", count = 1),
            CustomTrackerEntry(3, 5L, "2026-12-12", count = 1)
        )
        val report = CustomTrackerAnalyticsEngine.analyze(tracker, entries, today)
        assertEquals(0, report.currentStreakDays)
        assertEquals(3, report.longestStreakDays)
        assertEquals(1.0, report.averageIntervalDays!!, 0.001)
    }
    // endregion
}
