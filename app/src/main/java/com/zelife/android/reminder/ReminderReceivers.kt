package com.zelife.android.reminder

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.zelife.android.LifeButlerApp
import com.zelife.android.MainActivity
import com.zelife.android.R
import com.zelife.android.data.model.RepeatRule
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ReminderAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val todoId = intent.getLongExtra(ExactReminderScheduler.EXTRA_TODO_ID, -1L)
        val bedtime = todoId == ExactReminderScheduler.SLEEP_REMINDER_ID
        if (todoId <= 0L && !bedtime) return

        val title = intent.getStringExtra(ExactReminderScheduler.EXTRA_TODO_TITLE).orEmpty()
            .ifBlank { "zelife 日程提醒" }
        val notes = intent.getStringExtra(ExactReminderScheduler.EXTRA_TODO_NOTES).orEmpty()
        val repeatRule = RepeatRule.fromName(intent.getStringExtra(ExactReminderScheduler.EXTRA_REPEAT_RULE))
        val triggerAt = intent.getLongExtra(
            ExactReminderScheduler.EXTRA_TRIGGER_MILLIS,
            System.currentTimeMillis()
        )

        ExactReminderScheduler.ensureChannel(context)

        val openAppIntent = PendingIntent.getActivity(
            context,
            ExactReminderScheduler.requestCodeFor(todoId),
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val completeIntent = PendingIntent.getBroadcast(
            context,
            ExactReminderScheduler.requestCodeFor(todoId) + 100_000,
            Intent(context, ReminderActionReceiver::class.java).apply {
                action = ReminderActionReceiver.ACTION_COMPLETE
                putExtra(ExactReminderScheduler.EXTRA_TODO_ID, todoId)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val snoozeIntent = PendingIntent.getBroadcast(
            context,
            ExactReminderScheduler.requestCodeFor(todoId) + 200_000,
            Intent(context, ReminderActionReceiver::class.java).apply {
                action = ReminderActionReceiver.ACTION_SNOOZE_10M
                putExtra(ExactReminderScheduler.EXTRA_TODO_ID, todoId)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, ExactReminderScheduler.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_bell)
            .setContentTitle(title)
            .setContentText(notes.ifBlank { "已到达设定的精准提醒时间" })
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setContentIntent(openAppIntent)
            .apply {
                if (!bedtime) {
                    addAction(0, "标记完成", completeIntent)
                    addAction(0, "推迟10分钟", snoozeIntent)
                }
            }
            .build()

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(ExactReminderScheduler.requestCodeFor(todoId), notification)

        if (repeatRule != RepeatRule.NONE) {
            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val repo = (context.applicationContext as? LifeButlerApp)?.repository
                    if (bedtime) {
                        repo?.scheduleBedtimeReminder()
                        return@launch
                    }
                    val nextMillis = ReminderScheduleCalculator.nextTriggerMillis(
                        currentTriggerMillis = triggerAt,
                        repeatRule = repeatRule,
                        nowMillis = System.currentTimeMillis()
                    )
                    if (repo != null && nextMillis != null) {
                        repo.rescheduleTodoReminder(todoId, nextMillis)
                    }
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }
}

class ReminderActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val todoId = intent.getLongExtra(ExactReminderScheduler.EXTRA_TODO_ID, -1L)
        if (todoId <= 0L) return

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.cancel(ExactReminderScheduler.requestCodeFor(todoId))

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repo = (context.applicationContext as? LifeButlerApp)?.repository ?: return@launch
                when (intent.action) {
                    ACTION_COMPLETE -> repo.setTodoCompleted(todoId, true)
                    ACTION_SNOOZE_10M -> {
                        val snoozeAt = System.currentTimeMillis() + 10 * 60_000L
                        repo.rescheduleTodoReminder(todoId, snoozeAt)
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_COMPLETE = "com.zelife.android.ACTION_COMPLETE_TODO"
        const val ACTION_SNOOZE_10M = "com.zelife.android.ACTION_SNOOZE_10M"
    }
}

class BootRescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
            "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED" -> Unit
            else -> return
        }
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repo = (context.applicationContext as? LifeButlerApp)?.repository
                repo?.rescheduleAllFutureReminders()
            } finally {
                pendingResult.finish()
            }
        }
    }
}
