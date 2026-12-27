package com.vedantawachar22.studyflow.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.vedantawachar22.studyflow.data.PreferencesStore
import com.vedantawachar22.studyflow.data.StudyFlowDatabase

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (
            action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_TIME_CHANGED ||
            action == Intent.ACTION_TIMEZONE_CHANGED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED ||
            action == "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED"
        ) {
            AlarmScheduler.createNotificationChannels(context)
            val db = StudyFlowDatabase(context)
            val lead = PreferencesStore(context).getLeadMinutes()
            for (cls in db.getAllClasses()) {
                if (cls.alarmEnabled) {
                    AlarmScheduler.scheduleClassAlarms(context, cls, lead)
                }
            }
            val (_, completion) = TimerStateManager.reconcile(context)
            if (completion != null) {
                TimerStateManager.showCompletionNotification(context, completion)
            }
        }
    }
}
