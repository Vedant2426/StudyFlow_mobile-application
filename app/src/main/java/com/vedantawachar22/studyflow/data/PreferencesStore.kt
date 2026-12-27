package com.vedantawachar22.studyflow.data

import android.content.Context
import android.content.SharedPreferences

data class TimerSettings(
    val isFocus: Boolean = true,
    val subject: String = "",
    val focusMinutes: Int = 25,
    val breakMinutes: Int = 5
)

class PreferencesStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getThemeMode(): ThemeMode {
        val raw = prefs.getString(KEY_THEME, ThemeMode.SYSTEM.name)
        return ThemeMode.entries.firstOrNull { it.name == raw } ?: ThemeMode.SYSTEM
    }

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME, mode.name).apply()
    }

    fun getLeadMinutes(): Int = prefs.getInt(KEY_LEAD_MINUTES, DEFAULT_LEAD_MINUTES)

    fun setLeadMinutes(minutes: Int) {
        prefs.edit().putInt(KEY_LEAD_MINUTES, minutes.coerceIn(0, 60)).apply()
    }

    /** Idle timer configuration, persisted even when no timer is active. */
    fun getTimerSettings(): TimerSettings = TimerSettings(
        isFocus = prefs.getBoolean(KEY_TIMER_IS_FOCUS, true),
        subject = prefs.getString(KEY_TIMER_SUBJECT, "") ?: "",
        focusMinutes = prefs.getInt(KEY_TIMER_FOCUS_MIN, 25).coerceIn(1, 180),
        breakMinutes = prefs.getInt(KEY_TIMER_BREAK_MIN, 5).coerceIn(1, 60)
    )

    fun saveTimerSettings(settings: TimerSettings) {
        prefs.edit()
            .putBoolean(KEY_TIMER_IS_FOCUS, settings.isFocus)
            .putString(KEY_TIMER_SUBJECT, settings.subject)
            .putInt(KEY_TIMER_FOCUS_MIN, settings.focusMinutes)
            .putInt(KEY_TIMER_BREAK_MIN, settings.breakMinutes)
            .apply()
    }

    fun getActiveTimer(): ActiveTimerState? {
        if (!prefs.getBoolean(KEY_TIMER_ACTIVE, false)) return null
        val settings = getTimerSettings()
        return ActiveTimerState(
            isFocus = settings.isFocus,
            isRunning = prefs.getBoolean(KEY_TIMER_IS_RUNNING, false),
            isPaused = prefs.getBoolean(KEY_TIMER_IS_PAUSED, false),
            subject = settings.subject,
            focusMinutes = settings.focusMinutes,
            breakMinutes = settings.breakMinutes,
            totalSeconds = prefs.getInt(KEY_TIMER_TOTAL_SEC, settings.focusMinutes * 60),
            remainingSeconds = prefs.getInt(KEY_TIMER_REMAINING_SEC, settings.focusMinutes * 60),
            endsAtMillis = prefs.getLong(KEY_TIMER_ENDS_AT, 0L),
            startedAtMillis = prefs.getLong(KEY_TIMER_STARTED_AT, 0L)
        )
    }

    fun saveActiveTimer(state: ActiveTimerState?) {
        val editor = prefs.edit()
        if (state == null) {
            // Keep idle timer settings (subject, presets, mode) intact.
            editor.putBoolean(KEY_TIMER_ACTIVE, false)
                .remove(KEY_TIMER_IS_RUNNING)
                .remove(KEY_TIMER_IS_PAUSED)
                .remove(KEY_TIMER_TOTAL_SEC)
                .remove(KEY_TIMER_REMAINING_SEC)
                .remove(KEY_TIMER_ENDS_AT)
                .remove(KEY_TIMER_STARTED_AT)
        } else {
            editor.putBoolean(KEY_TIMER_ACTIVE, true)
                .putBoolean(KEY_TIMER_IS_RUNNING, state.isRunning)
                .putBoolean(KEY_TIMER_IS_PAUSED, state.isPaused)
                .putLong(KEY_TIMER_ENDS_AT, state.endsAtMillis)
                .putLong(KEY_TIMER_STARTED_AT, state.startedAtMillis)
                .putInt(KEY_TIMER_TOTAL_SEC, state.totalSeconds)
                .putInt(KEY_TIMER_REMAINING_SEC, state.remainingSeconds)
                .putBoolean(KEY_TIMER_IS_FOCUS, state.isFocus)
                .putString(KEY_TIMER_SUBJECT, state.subject)
                .putInt(KEY_TIMER_FOCUS_MIN, state.focusMinutes)
                .putInt(KEY_TIMER_BREAK_MIN, state.breakMinutes)
        }
        editor.apply()
    }

    companion object {
        private const val PREFS_NAME = "studyflow_prefs"
        private const val KEY_THEME = "theme_mode"
        private const val KEY_LEAD_MINUTES = "lead_minutes"
        const val DEFAULT_LEAD_MINUTES = 10

        private const val KEY_TIMER_ACTIVE = "timer_active"
        private const val KEY_TIMER_IS_RUNNING = "timer_is_running"
        private const val KEY_TIMER_IS_PAUSED = "timer_is_paused"
        private const val KEY_TIMER_TOTAL_SEC = "timer_total_sec"
        private const val KEY_TIMER_REMAINING_SEC = "timer_remaining_sec"
        private const val KEY_TIMER_ENDS_AT = "timer_ends_at"
        private const val KEY_TIMER_STARTED_AT = "timer_started_at"

        private const val KEY_TIMER_IS_FOCUS = "timer_is_focus"
        private const val KEY_TIMER_SUBJECT = "timer_subject"
        private const val KEY_TIMER_FOCUS_MIN = "timer_focus_min"
        private const val KEY_TIMER_BREAK_MIN = "timer_break_min"
    }
}
