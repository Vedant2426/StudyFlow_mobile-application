package com.vedantawachar22.studyflow.alarm

import android.content.Context
import com.vedantawachar22.studyflow.StudyFlowApp
import com.vedantawachar22.studyflow.data.ActiveTimerState
import com.vedantawachar22.studyflow.data.PreferencesStore
import com.vedantawachar22.studyflow.data.StudyFlowDatabase
import com.vedantawachar22.studyflow.data.StudySession
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Single authority for persisted timer state across app startup, reboot, the
 * AlarmManager receiver and the in-app ticker, so a session is logged at most once
 * with its real elapsed duration.
 */
object TimerStateManager {

    data class Completion(
        val isFocus: Boolean,
        val subject: String,
        val loggedSession: StudySession?
    )

    /** Whole seconds left, derived from the authoritative start time. */
    fun remainingSeconds(state: ActiveTimerState, nowMillis: Long = System.currentTimeMillis()): Int {
        val totalMs = state.totalSeconds * 1000L
        val elapsedMs = (nowMillis - state.startedAtMillis).coerceIn(0L, totalMs)
        return ((totalMs - elapsedMs) / 1000L).toInt().coerceIn(0, state.totalSeconds)
    }

    /**
     * Reconciles a timer after process death or reboot. A still-running timer has
     * its alarm re-armed for the real remaining time; an elapsed timer is completed
     * once and reports the session that should be announced to the user.
     */
    fun reconcile(
        context: Context,
        nowMillis: Long = System.currentTimeMillis()
    ): Pair<ActiveTimerState, Completion?> = synchronized(this) {
        val prefs = PreferencesStore(context)
        val saved = prefs.getActiveTimer()
        if (saved == null) {
            return@synchronized prefs.defaultTimer() to null
        }
        if (!saved.isRunning || saved.isPaused) {
            return@synchronized saved to null
        }
        val left = remainingSeconds(saved, nowMillis)
        if (left <= 0) {
            return@synchronized prefs.defaultTimer() to completeLocked(context, saved, nowMillis)
        }
        val restored = saved.copy(
            remainingSeconds = left,
            endsAtMillis = nowMillis + left * 1000L
        )
        prefs.saveActiveTimer(restored)
        AlarmScheduler.scheduleTimerAlarm(
            context = context,
            triggerAtMillis = restored.endsAtMillis,
            isFocus = restored.isFocus,
            subject = restored.subject
        )
        restored to null
    }

    /** Completes the active timer exactly once; safe to call from ticker and receiver. */
    fun complete(
        context: Context,
        nowMillis: Long = System.currentTimeMillis()
    ): Completion? = synchronized(this) {
        val saved = PreferencesStore(context).getActiveTimer() ?: return@synchronized null
        if (!saved.isRunning || saved.isPaused) return@synchronized null
        completeLocked(context, saved, nowMillis)
    }

    fun showCompletionNotification(context: Context, completion: Completion) {
        AlarmScheduler.showNotification(
            context = context,
            channelId = AlarmScheduler.CHANNEL_TIMER,
            notificationId = 999_002,
            title = if (completion.isFocus) "Focus session complete" else "Break is over",
            body = if (completion.isFocus) {
                "Logged \"${completion.subject.ifBlank { "Focus Session" }}\"."
            } else {
                "Ready for your next block?"
            }
        )
    }

    private fun PreferencesStore.defaultTimer(): ActiveTimerState {
        val settings = getTimerSettings()
        val total = settings.focusMinutes * 60
        return ActiveTimerState(
            isFocus = true,
            isRunning = false,
            isPaused = false,
            subject = settings.subject,
            focusMinutes = settings.focusMinutes,
            breakMinutes = settings.breakMinutes,
            totalSeconds = total,
            remainingSeconds = total,
            endsAtMillis = 0L,
            startedAtMillis = 0L
        )
    }

    private fun completeLocked(
        context: Context,
        saved: ActiveTimerState,
        nowMillis: Long
    ): Completion {
        val prefs = PreferencesStore(context)
        prefs.saveActiveTimer(null)
        AlarmScheduler.cancelTimerAlarm(context)

        val session = if (saved.isFocus) {
            val endedAt = minOf(nowMillis, saved.startedAtMillis + saved.totalSeconds * 1000L)
            StudySession(
                subject = saved.subject.ifBlank { "Focus Session" },
                startTimeMillis = saved.startedAtMillis,
                endTimeMillis = max(endedAt, saved.startedAtMillis),
                durationMinutes = max(1, (saved.totalSeconds / 60f).roundToInt())
            )
        } else null
        if (session != null) {
            StudyFlowDatabase(context).insertStudySession(session)
            (context.applicationContext as? StudyFlowApp)?.repository?.refreshStudySessions()
        }
        return Completion(isFocus = saved.isFocus, subject = saved.subject, loggedSession = session)
    }
}
