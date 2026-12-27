package com.vedantawachar22.studyflow.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class TimerAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Completing reads and clears the persisted active timer, logs the focus
        // session once and guards against late or duplicate alarm broadcasts.
        val completion = TimerStateManager.complete(context) ?: return
        TimerStateManager.showCompletionNotification(context, completion)
    }
}
