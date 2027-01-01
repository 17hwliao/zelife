package com.zelife.android.analytics

import com.zelife.android.data.model.*
import java.time.*
import java.time.temporal.ChronoUnit
import kotlin.math.roundToLong

object FinanceAnalyticsEngine {
    fun analyze(
        transactions: List<FinanceTransaction>,
        monthlyBudgetCents: Long,
        period: FinancePeriod = FinancePeriod.THIS_MONTH,
        today: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): FinanceAnalyticsReport {
        val days = transactions.asSequence().filter { it.type != TransactionType.TRANSFER }
            .groupBy { Instant.ofEpochMilli(it.occurredAtMillis).atZone(zoneId).toLocalDate() }
            .filterKeys { it <= today }
        val month = today.withDayOfMonth(1)
        val start = when (period) {
            FinancePeriod.THIS_MONTH -> month
            FinancePeriod.THIS_WEEK -> today.with(DayOfWeek.MONDAY)
            FinancePeriod.LAST_30_DAYS -> today.minusDays(29)
            FinancePeriod.ALL -> days.keys.minOrNull() ?: today
        }
        // Compare elapsed calendar days, clamping to the length of the previous month.
        val (previousStart, previousEnd) = when (period) {
            FinancePeriod.THIS_MONTH -> month.minusMonths(1) to today.minusMonths(1)
            FinancePeriod.THIS_WEEK -> start.minusWeeks(1) to today.minusWeeks(1)
            FinancePeriod.LAST_30_DAYS -> start.minusDays(30) to start.minusDays(1)
            FinancePeriod.ALL -> start to start.minusDays(1)
        }
        fun expenses(from: LocalDate, to: LocalDate) = days.filterKeys { it in from..to }
            .values.flatten().filter { it.type == TransactionType.EXPENSE }
        val current = expenses(start, today)
        val previous = expenses(previousStart, previousEnd)
        val spent = current.sumOf { it.amountCents }
        val last = previous.sumOf { it.amountCents }
        val monthSpent = expenses(month, today).sumOf { it.amountCents }
        val length = ChronoUnit.DAYS.between(start, today) + 1
        // Avoid allocating millions of empty days for malformed import timestamps.
        val dates = if (length > 36525) days.keys.sorted() else List(length.toInt()) { start.plusDays(it.toLong()) }
        val daily = dates.map { date ->
            val items = days[date].orEmpty()
            DailyAmountPoint(date, items.sumOf { if (it.type == TransactionType.EXPENSE) it.amountCents else 0L },
                items.sumOf { if (it.type == TransactionType.INCOME) it.amountCents else 0L })
        }
        val earned = daily.sumOf { it.incomeCents }
        val projected = (monthSpent.toDouble() * today.lengthOfMonth() / today.dayOfMonth).roundToLong()
        val remaining = today.lengthOfMonth() - today.dayOfMonth + 1
        fun ratio(amount: Long, base: Long) = if (base > 0) amount.toFloat() / base else 0f
        fun delta(amount: Long, base: Long) = if (base > 0) ratio(amount - base, base) else null
        val previousTotals = previous.groupBy { it.category }.mapValues { it.value.sumOf { tx -> tx.amountCents } }
        val categories = current.groupBy { it.category }.map { (name, items) ->
            val total = items.sumOf { it.amountCents }
            val old = previousTotals[name] ?: 0
            CategoryBreakdownItem(name, total, ratio(total, spent), items.size, old, delta(total, old))
        }.sortedByDescending { it.amountCents }
        val top = current.sortedByDescending { it.amountCents }.take(5)
        val alerts = buildList {
            if (monthlyBudgetCents > 0 && projected > monthlyBudgetCents)
                add("本月预计超支 ${Formatters.formatCurrency(projected - monthlyBudgetCents)}")
            categories.firstOrNull()?.takeIf { it.shareRatio >= .5f }?.let {
                add("${it.category}占比达 ${(it.shareRatio * 100).toInt()}%")
            }
            top.firstOrNull()?.takeIf { it.amountCents >= 50_000 || monthlyBudgetCents > 0 && it.amountCents > monthlyBudgetCents / 5 }
                ?.let { add("大额单笔支出 · ${it.category} ${Formatters.formatCurrency(it.amountCents)}") }
            days.filterKeys { it >= start }.values.flatMap { items ->
                items.filter { it.type == TransactionType.EXPENSE }.groupingBy { it.category }.eachCount().entries
            }.maxByOrNull { it.value }?.takeIf { it.value >= 5 }?.let { add("${it.key}单日高频消费 ${it.value} 笔") }
        }
        return FinanceAnalyticsReport(period, spent, earned, earned - spent, ratio(earned - spent, earned),
            last, delta(spent, last), spent / length, projected, (monthlyBudgetCents - monthSpent).coerceAtLeast(0) / remaining,
            ratio(monthSpent, monthlyBudgetCents), categories, daily, top, alerts)
    }
}
