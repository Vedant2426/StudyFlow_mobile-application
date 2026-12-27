package com.vedantawachar22.studyflow.alarm

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.vedantawachar22.studyflow.MainActivity
import com.vedantawachar22.studyflow.data.ClassSession
import com.vedantawachar22.studyflow.data.StudyTime
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters

object AlarmScheduler {

    const val CHANNEL_CLASSES = "class_reminders_channel"
    const val CHANNEL_TIMER = "study_timer_channel"

    const val EXTRA_CLASS_ID = "extra_class_id"
    const val EXTRA_DAY_OF_WEEK = "extra_day_of_week"
    const val EXTRA_SUBJECT = "extra_subject"
    const val EXTRA_ROOM = "extra_room"
    const val EXTRA_START_TIME = "extra_start_time"
    const val EXTRA_LEAD_MINUTES = "extra_lead_minutes"
    const val EXTRA_TIMER_IS_FOCUS = "extra_timer_is_focus"
    const val EXTRA_TIMER_SUBJECT = "extra_timer_subject"

    private const val TIMER_REQUEST_CODE = 999_001

    fun createNotificationChannels(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val alarmSound: Uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val audioAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val classChannel = NotificationChannel(
            CHANNEL_CLASSES,
            "Class Reminders",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Alerts before your scheduled classes begin"
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 250, 200, 250)
            enableLights(true)
            lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
            setSound(alarmSound, audioAttrs)
        }

        val timerChannel = NotificationChannel(
            CHANNEL_TIMER,
            "Focus Timer Alerts",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Alerts when a focus or break session finishes"
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 300, 150, 300)
            enableLights(true)
            lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
            setSound(alarmSound, audioAttrs)
        }

        manager.createNotificationChannel(classChannel)
        manager.createNotificationChannel(timerChannel)
    }

    fun canScheduleExactAlarms(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        return am.canScheduleExactAlarms()
    }

    fun openExactAlarmSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(intent) }
        }
    }

    fun scheduleClassAlarms(context: Context, cls: ClassSession, leadMinutes: Int) {
        if (!cls.alarmEnabled || cls.id <= 0L) return
        for (day in cls.days) {
            scheduleSingleClassDayAlarm(
                context = context,
                classId = cls.id,
                dayOfWeek = day,
                subject = cls.subject,
                room = cls.room,
                startTime = cls.startTime,
                leadMinutes = leadMinutes
            )
        }
    }

    /**
     * Computes the next future trigger timestamp for a recurring weekly class
     * using ZonedDateTime so subtracting [leadMinutes] across midnight or week
     * boundaries is always exact.
     */
    fun computeNextTriggerMillis(
        dayOfWeek: Int,
        startTime24: String,
        leadMinutes: Int,
        now: ZonedDateTime = ZonedDateTime.now(ZoneId.systemDefault())
    ): Long? {
        val localTime = StudyTime.parseTime(startTime24) ?: return null
        val targetDow = DayOfWeek.of(dayOfWeek.coerceIn(1, 7))
        val zone = now.zone

        var candidateDate: LocalDate = now.toLocalDate()
            .with(TemporalAdjusters.nextOrSame(targetDow))
        var trigger = ZonedDateTime.of(candidateDate, localTime, zone)
            .minusMinutes(leadMinutes.toLong())

        // Always strictly in the future (with a 1-second safety margin)
        if (!trigger.isAfter(now.plusSeconds(1))) {
            candidateDate = candidateDate.plusWeeks(1)
            trigger = ZonedDateTime.of(candidateDate, localTime, zone)
                .minusMinutes(leadMinutes.toLong())
        }
        return trigger.toInstant().toEpochMilli()
    }

    fun scheduleSingleClassDayAlarm(
        context: Context,
        classId: Long,
        dayOfWeek: Int,
        subject: String,
        room: String,
        startTime: String,
        leadMinutes: Int
    ) {
        val triggerAtMillis = computeNextTriggerMillis(dayOfWeek, startTime, leadMinutes) ?: return
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

        val intent = Intent(context, ClassAlarmReceiver::class.java).apply {
            action = "com.vedantawachar22.studyflow.ACTION_CLASS_ALARM"
            putExtra(EXTRA_CLASS_ID, classId)
            putExtra(EXTRA_DAY_OF_WEEK, dayOfWeek)
            putExtra(EXTRA_SUBJECT, subject)
            putExtra(EXTRA_ROOM, room)
            putExtra(EXTRA_START_TIME, startTime)
            putExtra(EXTRA_LEAD_MINUTES, leadMinutes)
        }

        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCodeFor(classId, dayOfWeek),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        scheduleExactOrFallback(am, triggerAtMillis, pendingIntent)
    }

    fun cancelClassAlarms(context: Context, cls: ClassSession) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        // Cancel for all 7 days to avoid orphans after edits
        for (day in 1..7) {
            val intent = Intent(context, ClassAlarmReceiver::class.java).apply {
                action = "com.vedantawachar22.studyflow.ACTION_CLASS_ALARM"
            }
            val pi = PendingIntent.getBroadcast(
                context,
                requestCodeFor(cls.id, day),
                intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (pi != null) {
                am.cancel(pi)
                pi.cancel()
            }
        }
    }

    fun scheduleTimerAlarm(context: Context, triggerAtMillis: Long, isFocus: Boolean, subject: String) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, TimerAlarmReceiver::class.java).apply {
            action = "com.vedantawachar22.studyflow.ACTION_TIMER_ALARM"
            putExtra(EXTRA_TIMER_IS_FOCUS, isFocus)
            putExtra(EXTRA_TIMER_SUBJECT, subject)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            TIMER_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        scheduleExactOrFallback(am, triggerAtMillis, pi)
    }

    fun cancelTimerAlarm(context: Context) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, TimerAlarmReceiver::class.java).apply {
            action = "com.vedantawachar22.studyflow.ACTION_TIMER_ALARM"
        }
        val pi = PendingIntent.getBroadcast(
            context,
            TIMER_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pi != null) {
            am.cancel(pi)
            pi.cancel()
        }
    }

    private fun scheduleExactOrFallback(
        am: AlarmManager,
        triggerAtMillis: Long,
        pendingIntent: PendingIntent
    ) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !am.canScheduleExactAlarms()) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
            } else {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
            }
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
        }
    }

    fun showNotification(
        context: Context,
        channelId: String,
        notificationId: Int,
        title: String,
        body: String
    ) {
        createNotificationChannels(context)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPi = PendingIntent.getActivity(
            context,
            notificationId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(contentPi)
            .build()

        val manager = NotificationManagerCompat.from(context)
        if (manager.areNotificationsEnabled()) {
            runCatching {
                manager.notify(notificationId, notification)
            }
        }
    }

    private fun requestCodeFor(classId: Long, dayOfWeek: Int): Int =
        ((classId % 100_000L).toInt() * 10) + dayOfWeek
}
