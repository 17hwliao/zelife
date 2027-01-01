package com.zelife.android.analytics

import com.zelife.android.data.model.*
import java.time.*
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

object SleepAnalyticsEngine {
    fun analyze(
        records: List<SleepRecord>,
        config: SleepScheduleConfig = SleepScheduleConfig(),
        windowDays: Int = 7,
        today: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): SleepAnalyticsReport {
        require(windowDays > 0)
        val target = config.targetMinutes.coerceIn(1, 1440)
        fun local(ms: Long) = Instant.ofEpochMilli(ms).atZone(zoneId)
        fun window(end: LocalDate) = records.filter {
            it.durationMinutes > 0 && local(it.wakeTimeMillis).toLocalDate() in end.minusDays(windowDays - 1L)..end
        }
        val recent = window(today).sortedByDescending { it.wakeTimeMillis }
        val previous = window(today.minusDays(windowDays.toLong()))
        val n = recent.size
        fun duration(items: List<SleepRecord>) = items.sumOf { it.durationMinutes.toLong() }.toDouble() / items.size.coerceAtLeast(1)
        val avg = duration(recent).roundToInt()
        val debt = recent.sumOf { target - it.durationMinutes }
        val quality = recent.sumOf { it.qualityScore.coerceIn(1, 5) }.toFloat() / n.coerceAtLeast(1)
        fun minute(ms: Long) = local(ms).toLocalTime().toSecondOfDay() / 60
        fun sinceNoon(m: Int) = (m + 720) % 1440
        fun distance(a: Int, b: Int) = Math.floorMod(a - b + 720, 1440) - 720
        val beds = recent.map { sinceNoon(minute(it.bedTimeMillis)) }
        val wakes = recent.map { distance(minute(it.wakeTimeMillis), config.wakeGoalMinutes) }
        val mean = beds.sum().toDouble() / n.coerceAtLeast(1)
        val deviation = sqrt(beds.sumOf { (it - mean) * (it - mean) } / n.coerceAtLeast(1)).roundToInt()
        val late = beds.count { it > sinceNoon(config.bedtimeGoalMinutes) }
        fun clock(m: Int) = if (n == 0) "--:--" else LocalTime.ofSecondOfDay(Math.floorMod(m, 1440) * 60L).toString()
        val trend = if (n > 0 && previous.isNotEmpty()) avg - duration(previous).roundToInt() else null
        // Per-night duration 50%, regularity 20%, quality 20%, wake schedule 10%.
        val score = if (n == 0) 0 else (
            recent.sumOf { minOf(it.durationMinutes, target).toDouble() / target } * 50 / n +
                20 * (1 - deviation / 120.0).coerceAtLeast(0.0) + quality * 4 +
                10 * (1 - wakes.sumOf { abs(it) } / (120.0 * n)).coerceAtLeast(0.0)
            ).roundToInt().coerceIn(0, 100)
        val insights = buildList {
            if (n == 0) add("本周期暂无睡眠记录，起床后打卡即可开始统计。")
            else {
                add("近 ${windowDays} 天记录 $n 次，平均 $avg 分钟，评分 $score 分。")
                add(if (debt > 0) "累计欠睡 $debt 分钟，建议提前 15 分钟准备入睡。" else "累计睡眠盈余 ${-debt} 分钟。")
                if (late > 0) add("晚于目标入睡 $late 次，可开启睡前提醒。")
                if (deviation > 45) add("入睡波动约 $deviation 分钟，建议固定起床时间。")
                trend?.let { add("平均时长较上一周期变化 $it 分钟。") }
            }
        }
        return SleepAnalyticsReport(windowDays, n, avg, target, debt, recent.count { it.durationMinutes >= target },
            score, clock(mean.roundToInt() + 720), clock(config.wakeGoalMinutes + (wakes.sum().toDouble() / n.coerceAtLeast(1)).roundToInt()),
            deviation, late, quality, trend, recent, insights)
    }
}
