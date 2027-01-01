package com.zelife.android.reminder

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.provider.Settings
import com.zelife.android.MainActivity
import com.zelife.android.R
import com.zelife.android.data.model.TodoItem

object ExactReminderScheduler {
    const val SLEEP_REMINDER_ID = -1001L
    const val CHANNEL_ID = "zelife_exact_reminders_v1"
    const val EXTRA_TODO_ID = "extra_todo_id"
    const val EXTRA_TODO_TITLE = "extra_todo_title"
    const val EXTRA_TODO_NOTES = "extra_todo_notes"
    const val EXTRA_REPEAT_RULE = "extra_repeat_rule"
    const val EXTRA_TRIGGER_MILLIS = "extra_trigger_millis"

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return

        val alarmSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val audioAttr = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.reminder_channel_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.reminder_channel_desc)
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 280, 160, 280)
            setSound(alarmSound, audioAttr)
            setBypassDnd(true)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(channel)
    }

    fun canScheduleExactAlarms(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        return alarmManager.canScheduleExactAlarms()
    }

    fun exactAlarmSettingsIntent(context: Context): Intent? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
        return Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
            data = android.net.Uri.parse("package:${context.packageName}")
        }
    }

    fun schedule(context: Context, todo: TodoItem): Boolean {
        val triggerAt = todo.remindAtMillis ?: return false
        if (todo.isCompleted || triggerAt <= System.currentTimeMillis()) {
            cancel(context, todo.id)
            return false
        }

        ensureChannel(context)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val operation = buildAlarmPendingIntent(context, todo, triggerAt)

        return try {
            if (canScheduleExactAlarms(context)) {
                // setAlarmClock wakes the device reliably at the exact minute even in Doze mode
                val showIntent = PendingIntent.getActivity(
                    context,
                    todo.id.toInt(),
                    Intent(context, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                val info = AlarmManager.AlarmClockInfo(triggerAt, showIntent)
                alarmManager.setAlarmClock(info, operation)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, operation)
            }
            true
        } catch (_: SecurityException) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, operation)
            false
        }
    }

    fun cancel(context: Context, todoId: Long) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, ReminderAlarmReceiver::class.java)
        val pi = PendingIntent.getBroadcast(
            context,
            requestCodeFor(todoId),
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pi != null) {
            alarmManager.cancel(pi)
            pi.cancel()
        }
    }

    private fun buildAlarmPendingIntent(
        context: Context,
        todo: TodoItem,
        triggerAtMillis: Long
    ): PendingIntent {
        val intent = Intent(context, ReminderAlarmReceiver::class.java).apply {
            putExtra(EXTRA_TODO_ID, todo.id)
            putExtra(EXTRA_TODO_TITLE, todo.title)
            putExtra(EXTRA_TODO_NOTES, todo.notes)
            putExtra(EXTRA_REPEAT_RULE, todo.repeatRule.name)
            putExtra(EXTRA_TRIGGER_MILLIS, triggerAtMillis)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCodeFor(todo.id),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun requestCodeFor(todoId: Long): Int = if (todoId == SLEEP_REMINDER_ID) -1001 else (todoId and 0x7FFFFFFFL).toInt()
}
