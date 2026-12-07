package com.lifebutler.android.reminder

import com.lifebutler.android.data.model.RepeatRule
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId

object ReminderScheduleCalculator {
    /**
     * Computes the next reminder timestamp in epoch millis based on repeat rule.
     * Returns null for one-shot reminders (RepeatRule.NONE).
     */
    fun nextTriggerMillis(
        currentTriggerMillis: Long,
        repeatRule: RepeatRule,
        nowMillis: Long = currentTriggerMillis,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long? {
        if (repeatRule == RepeatRule.NONE) return null

        var next = Instant.ofEpochMilli(currentTriggerMillis).atZone(zoneId)
        val anchorNow = Instant.ofEpochMilli(nowMillis).atZone(zoneId)

        fun stepOnce() {
            next = when (repeatRule) {
                RepeatRule.NONE -> next
                RepeatRule.DAILY -> next.plusDays(1)
                RepeatRule.WEEKLY -> next.plusWeeks(1)
                RepeatRule.WEEKDAYS -> {
                    var candidate = next.plusDays(1)
                    while (candidate.dayOfWeek == DayOfWeek.SATURDAY || candidate.dayOfWeek == DayOfWeek.SUNDAY) {
                        candidate = candidate.plusDays(1)
                    }
                    candidate
                }
            }
        }

        stepOnce()
        var guard = 0
        while (!next.isAfter(anchorNow) && guard < 400) {
            stepOnce()
            guard++
        }
        return next.toInstant().toEpochMilli()
    }
}
