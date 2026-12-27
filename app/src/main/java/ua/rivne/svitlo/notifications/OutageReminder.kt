package ua.rivne.svitlo.notifications

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import ua.rivne.svitlo.MainActivity
import ua.rivne.svitlo.R
import ua.rivne.svitlo.data.ALL_QUEUES
import ua.rivne.svitlo.data.DaySchedule
import ua.rivne.svitlo.data.ScheduleDiffMessage
import ua.rivne.svitlo.data.TimeInterval
import ua.rivne.svitlo.data.buildReminderShareText
import ua.rivne.svitlo.data.kyivZone
import ua.rivne.svitlo.data.nowInKyiv

/**
 * Планує локальні нагадування про початок відключення для обраної черги.
 * Нагадування ставляться на найближчі інтервали сьогодні та (якщо опубліковано) завтра.
 */
object OutageReminderScheduler {
    private const val REQUEST_BASE = 2100
    private const val MAX_ALARMS_PER_DAY = 24

    const val EXTRA_QUEUE = "queue"
    const val EXTRA_START = "start_minute"
    const val EXTRA_END = "end_minute"
    const val EXTRA_LEAD = "lead_minutes"
    const val EXTRA_DAY_LABEL = "day_label"

    /**
     * Чи дозволено застосунку ставити точні будильники (Android 12+).
     * Без цього дозволу нагадування ставиться як неточний будильник і може затриматися системою.
     */
    fun canScheduleExactAlarms(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val alarmManager = context.applicationContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        return alarmManager.canScheduleExactAlarms()
    }

    fun schedule(
        context: Context,
        queue: String,
        today: DaySchedule,
        tomorrow: DaySchedule?,
        leadMinutes: Int
    ) {
        val app = context.applicationContext
        cancel(app)
        if (queue !in ALL_QUEUES) return

        val safeLead = if (leadMinutes in listOf(15, 30, 60)) leadMinutes else 30
        val now = nowInKyiv()
        val zone = kyivZone()
        val nowMillis = System.currentTimeMillis()
        val alarmManager = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager

        val days = listOfNotNull(today, tomorrow)
        for ((dayIndex, day) in days.withIndex()) {
            val intervals = day.forQueue(queue).take(MAX_ALARMS_PER_DAY)
            intervals.forEachIndexed { index, interval ->
                val startDateTime = day.date.atStartOfDay().plusMinutes(interval.startMinute.toLong())
                val startMillis = startDateTime.atZone(zone).toInstant().toEpochMilli()
                // Якщо відключення вже почалося або минуло — не плануємо.
                if (startMillis <= nowMillis + 30_000L) return@forEachIndexed

                val triggerDateTime = startDateTime.minusMinutes(safeLead.toLong())
                val plannedTriggerMillis = triggerDateTime.atZone(zone).toInstant().toEpochMilli()
                // Якщо час нагадування вже минув, але відключення ще попереду — нагадуємо одразу.
                val triggerMillis = if (triggerDateTime.isAfter(now.plusSeconds(2))) {
                    plannedTriggerMillis
                } else {
                    nowMillis + 2_000L
                }

                val requestCode = REQUEST_BASE + dayIndex * 100 + index
                val intent = Intent(app, OutageReminderReceiver::class.java).apply {
                    action = OutageReminderReceiver.ACTION_REMIND
                    putExtra(EXTRA_QUEUE, queue)
                    putExtra(EXTRA_START, interval.startMinute)
                    putExtra(EXTRA_END, interval.endMinute)
                    putExtra(EXTRA_LEAD, safeLead)
                    putExtra(EXTRA_DAY_LABEL, day.date.toString())
                }
                val pendingIntent = PendingIntent.getBroadcast(
                    app,
                    requestCode,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                scheduleAlarm(alarmManager, triggerMillis, pendingIntent)
            }
        }
    }

    fun cancel(context: Context) {
        val app = context.applicationContext
        val alarmManager = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        for (dayIndex in 0..1) {
            for (index in 0 until MAX_ALARMS_PER_DAY) {
                val requestCode = REQUEST_BASE + dayIndex * 100 + index
                val intent = Intent(app, OutageReminderReceiver::class.java).apply {
                    action = OutageReminderReceiver.ACTION_REMIND
                }
                val pendingIntent = PendingIntent.getBroadcast(
                    app,
                    requestCode,
                    intent,
                    PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
                )
                if (pendingIntent != null) {
                    alarmManager.cancel(pendingIntent)
                    pendingIntent.cancel()
                }
            }
        }
    }

    private fun scheduleAlarm(alarmManager: AlarmManager, triggerMillis: Long, pendingIntent: PendingIntent) {
        val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
        if (canExact) {
            try {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pendingIntent)
                return
            } catch (_: SecurityException) {
                // На Android 12+ точний будильник може бути заборонений — використаємо неточний.
            }
        }
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pendingIntent)
    }
}

/**
 * Приймає будильник нагадування та показує системне сповіщення.
 */
class OutageReminderReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_REMIND = "ua.rivne.svitlo.action.OUTAGE_REMIND"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_REMIND) return
        val queue = intent.getStringExtra(OutageReminderScheduler.EXTRA_QUEUE) ?: return
        val start = intent.getIntExtra(OutageReminderScheduler.EXTRA_START, -1)
        val end = intent.getIntExtra(OutageReminderScheduler.EXTRA_END, -1)
        if (start !in 0 until 1440 || end <= start) return
        val dayIso = intent.getStringExtra(OutageReminderScheduler.EXTRA_DAY_LABEL)
        val now = nowInKyiv()
        // Якщо будильник через неточність системи спрацював для іншої дати або вже після завершення
        // відключення — не показуємо застаріле нагадування.
        if (dayIso != null && dayIso != now.toLocalDate().toString()) return
        val nowMinute = now.hour * 60 + now.minute
        if (nowMinute >= end) return

        val remainingMinutes = (start - nowMinute).coerceAtLeast(0)
        val range = "${TimeInterval.formatMinute(start)} – ${TimeInterval.formatMinute(end)}"

        val title = "Світло Рівне: скоро відключення"
        val text = buildString {
            append("Черга ").append(queue).append(": відключення о ").append(range)
            if (remainingMinutes > 0) {
                append(" — орієнтовно через ").append(remainingMinutes).append(" хв.")
            } else {
                append(" — вже за графіком.")
            }
            append(" ").append(OutageNotifications.REMINDER_TIP)
        }

        OutageNotifications.show(
            context = context,
            channelId = OutageNotifications.CHANNEL_REMINDERS,
            channelName = "Нагадування про відключення",
            channelDescription = "Попередження про заплановане відключення електроенергії",
            notificationId = 3000 + (queue.hashCode() and 0x0FFF),
            title = title,
            text = text,
            highPriority = true,
            shareText = buildReminderShareText(
                queue = queue,
                startMinute = start,
                endMinute = end,
                updatedAt = dayIso
            )
        )
    }
}

/**
 * Обробляє натискання «Поділитися» в сповіщенні: відкриває системний вибір застосунку
 * (Telegram, Viber тощо) з готовим текстом графіка.
 */
class ShareTextReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_SHARE = "ua.rivne.svitlo.action.SHARE_TEXT"
        const val EXTRA_TEXT = "share_text"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_SHARE) return
        val text = intent.getStringExtra(EXTRA_TEXT)?.takeIf { it.isNotBlank() } ?: return
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Світло Рівне — графік відключень")
            putExtra(Intent.EXTRA_TEXT, text)
        }
        val chooser = Intent.createChooser(send, "Поділитися графіком").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(chooser)
        } catch (_: Exception) {
            // На пристрої може не бути застосунків для надсилання тексту.
        }
    }
}

/**
 * Спільні функції для показу сповіщень застосунку.
 */
object OutageNotifications {
    const val CHANNEL_REMINDERS = "outage_reminders"
    const val CHANNEL_CHANGES = "schedule_changes"
    const val REMINDER_TIP = "Порада: перевірте заряд телефону та павербанка."

    fun canNotify(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    fun show(
        context: Context,
        channelId: String,
        channelName: String,
        channelDescription: String,
        notificationId: Int,
        title: String,
        text: String,
        highPriority: Boolean,
        shareText: String? = null
    ) {
        if (!canNotify(context)) return
        val app = context.applicationContext
        val manager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (manager.getNotificationChannel(channelId) == null) {
                val channel = NotificationChannel(
                    channelId,
                    channelName,
                    if (highPriority) NotificationManager.IMPORTANCE_HIGH else NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = channelDescription
                }
                manager.createNotificationChannel(channel)
            }
        }

        val openIntent = Intent(app, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            app,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(app, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(if (highPriority) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(if (highPriority) NotificationCompat.CATEGORY_REMINDER else NotificationCompat.CATEGORY_STATUS)
            .setColor(0xFFFACC15.toInt())
            .setAutoCancel(true)
            .setContentIntent(contentIntent)

        if (!shareText.isNullOrBlank()) {
            val shareIntent = Intent(app, ShareTextReceiver::class.java).apply {
                action = ShareTextReceiver.ACTION_SHARE
                putExtra(ShareTextReceiver.EXTRA_TEXT, shareText)
            }
            val sharePendingIntent = PendingIntent.getBroadcast(
                app,
                notificationId,
                shareIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(
                R.drawable.ic_share,
                "Поділитися",
                sharePendingIntent
            )
        }

        val notification = builder.build()

        try {
            manager.notify(notificationId, notification)
        } catch (_: SecurityException) {
            // Дозвіл могли відкликати між перевіркою та показом.
        }
    }

    /**
     * Показує сповіщення про зміну графіка з коротким описом різниці.
     */
    fun notifyScheduleDiff(
        context: Context,
        message: ScheduleDiffMessage,
        shareText: String? = null
    ) {
        show(
            context = context,
            channelId = CHANNEL_CHANGES,
            channelName = "Зміни графіка",
            channelDescription = "Сповіщення про новий або змінений графік відключень",
            notificationId = 3100,
            title = message.title,
            text = message.text,
            highPriority = false,
            shareText = shareText
        )
    }
}
