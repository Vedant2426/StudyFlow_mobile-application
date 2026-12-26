package com.vedantawachar22.studyflow.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class TimerAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val isFocus = intent.getBooleanExtra(AlarmScheduler.EXTRA_TIMER_IS_FOCUS, true)
        val subject = intent.getStringExtra(AlarmScheduler.EXTRA_TIMER_SUBJECT).orEmpty()

        val title = if (isFocus) "Focus session complete" else "Break is over"
        val body = if (isFocus) {
            if (subject.isNotBlank()) "Great job on \"$subject\"!" else "Nice work! Time for a short break."
        } else {
            "Ready to start your next focus block?"
        }

        AlarmScheduler.showNotification(
            context = context,
            channelId = AlarmScheduler.CHANNEL_TIMER,
            notificationId = 999_002,
            title = title,
            body = body
        )
    }
}
