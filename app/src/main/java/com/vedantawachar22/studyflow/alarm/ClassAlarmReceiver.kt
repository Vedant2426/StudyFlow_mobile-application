package com.vedantawachar22.studyflow.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.vedantawachar22.studyflow.data.PreferencesStore
import com.vedantawachar22.studyflow.data.StudyFlowDatabase
import com.vedantawachar22.studyflow.data.StudyTime

class ClassAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val classId = intent.getLongExtra(AlarmScheduler.EXTRA_CLASS_ID, -1L)
        val dayOfWeek = intent.getIntExtra(AlarmScheduler.EXTRA_DAY_OF_WEEK, 1)

        // Always verify against current saved state: an in-flight broadcast must not
        // notify or re-arm an alarm for a class that was edited, disabled or deleted.
        val current = StudyFlowDatabase(context).getAllClasses().firstOrNull { it.id == classId }
        if (current == null || !current.alarmEnabled || dayOfWeek !in current.days) return

        val subject = current.subject
        val room = current.room
        val startTime = current.startTime
        val leadMinutes = PreferencesStore(context).getLeadMinutes()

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

        // Immediately schedule next week's exact alarm with authoritative saved values
        AlarmScheduler.scheduleSingleClassDayAlarm(
            context = context,
            classId = current.id,
            dayOfWeek = dayOfWeek,
            subject = subject,
            room = room,
            startTime = startTime,
            leadMinutes = leadMinutes
        )
    }
}
