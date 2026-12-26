package com.vedantawachar22.studyflow.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.vedantawachar22.studyflow.data.StudyTime

class ClassAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val classId = intent.getLongExtra(AlarmScheduler.EXTRA_CLASS_ID, -1L)
        val dayOfWeek = intent.getIntExtra(AlarmScheduler.EXTRA_DAY_OF_WEEK, 1)
        val subject = intent.getStringExtra(AlarmScheduler.EXTRA_SUBJECT) ?: "Class"
        val room = intent.getStringExtra(AlarmScheduler.EXTRA_ROOM).orEmpty()
        val startTime = intent.getStringExtra(AlarmScheduler.EXTRA_START_TIME).orEmpty()
        val leadMinutes = intent.getIntExtra(AlarmScheduler.EXTRA_LEAD_MINUTES, 10)

        val timeText = StudyTime.formatTimeDisplay(startTime)
        val roomPart = if (room.isNotBlank()) " in $room" else ""
        val leadPart = if (leadMinutes > 0) "starts in $leadMinutes min" else "starts now"

        AlarmScheduler.showNotification(
            context = context,
            channelId = AlarmScheduler.CHANNEL_CLASSES,
            notificationId = ((classId % 100_000L).toInt() * 10) + dayOfWeek,
            title = "Upcoming: $subject",
            body = "$subject $leadPart ($timeText)$roomPart."
        )

        // Immediately schedule next week's exact alarm
        if (classId > 0L && startTime.isNotBlank()) {
            AlarmScheduler.scheduleSingleClassDayAlarm(
                context = context,
                classId = classId,
                dayOfWeek = dayOfWeek,
                subject = subject,
                room = room,
                startTime = startTime,
                leadMinutes = leadMinutes
            )
        }
    }
}
