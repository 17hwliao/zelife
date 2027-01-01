package com.zelife.android.analytics

import com.zelife.android.data.model.*
import java.time.*
import java.time.temporal.ChronoUnit

object CustomTrackerAnalyticsEngine {
    fun analyze(
        tracker: CustomTracker,
        entries: List<CustomTrackerEntry>,
        today: LocalDate = LocalDate.now()
    ): CustomTrackerAnalyticsReport {
        val items = entries.filter { it.trackerId == tracker.id && it.count > 0 }
            .groupBy { LocalDate.parse(it.occurredDate) }.filterKeys { it <= today }.toSortedMap()
        val dates = items.keys.toList()
        fun List<CustomTrackerEntry>.value() = mapNotNull { it.numericValue }.takeIf { it.isNotEmpty() }?.sum()?.takeIf { it.isFinite() }
        val timeline = List(30) {
            val date = today.minusDays(29L - it)
            val rows = items[date].orEmpty()
            CustomTrackerDailyPoint(date.toString(), rows.sumOf { it.count }, rows.value())
        }
        var current = 0
        var longest = 0
        dates.forEach { date ->
            current = if (items.containsKey(date.minusDays(1))) current + 1 else 1
            longest = maxOf(current, longest)
        }
        if (dates.lastOrNull() != today) current = 0
        val interval = if (dates.size < 2) null else ChronoUnit.DAYS.between(dates.first(), dates.last()).toDouble() / (dates.size - 1)
        val recent = timeline.takeLast(7).sumOf { it.totalCount }
        val previous = timeline.dropLast(7).takeLast(7).sumOf { it.totalCount }
        val all = items.values.flatten()
        val count = all.sumOf { it.count }
        val total = all.value()
        val lines = buildList {
            add("${tracker.name} · 共 $count 次，活跃 ${dates.size} 天，最长连续 $longest 天。")
            total?.let { add("累计 $it ${tracker.unit}。") }
            add("近 7 天 $recent 次，前 7 天 $previous 次，变化 ${recent - previous} 次。")
            interval?.let { add("平均每 ${Math.round(it * 10) / 10.0} 天记录一次。") }
            tracker.targetPerWeek?.let { add("按近 7 天计算，距每周目标还差 ${maxOf(0, it - recent)} 次。") }
        }
        return CustomTrackerAnalyticsReport(tracker, all.size, count, total, dates.size, recent, previous,
            current, longest, interval, dates.lastOrNull()?.toString(), timeline, lines)
    }
}
