package com.vedantawachar22.studyflow.alarm

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.vedantawachar22.studyflow.data.ActiveTimerState
import com.vedantawachar22.studyflow.data.PreferencesStore
import com.vedantawachar22.studyflow.data.StudyFlowDatabase
import com.vedantawachar22.studyflow.data.TimerSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TimerRestorationTest {

    private lateinit var context: Context
    private lateinit var prefs: PreferencesStore
    private lateinit var db: StudyFlowDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        prefs = PreferencesStore(context)
        db = StudyFlowDatabase(context)
        prefs.saveActiveTimer(null)
    }

    private fun runningTimer(startedAtMillis: Long, totalSeconds: Int = 25 * 60): ActiveTimerState =
        ActiveTimerState(
            isFocus = true,
            isRunning = true,
            isPaused = false,
            subject = "Algorithms",
            focusMinutes = 25,
            breakMinutes = 5,
            totalSeconds = totalSeconds,
            remainingSeconds = totalSeconds,
            endsAtMillis = startedAtMillis + totalSeconds * 1000L,
            startedAtMillis = startedAtMillis
        )

    @Test
    fun `reconcile re-arms timer alarm with real remaining time after reboot`() {
        val now = System.currentTimeMillis()
        val startedAt = now - 10 * 60 * 1000L
        prefs.saveActiveTimer(runningTimer(startedAt))

        val (restored, completion) = TimerStateManager.reconcile(context, now)

        assertNull(completion)
        assertTrue(restored.isRunning)
        assertTrue(restored.remainingSeconds in (15 * 60 - 1)..(15 * 60 + 1))
        val alarm = Shadows.shadowOf(context.getSystemService(Context.ALARM_SERVICE) as android.app.AlarmManager)
            .peekNextScheduledAlarm()
        assertNotNull(alarm)
        val expected = now + restored.remainingSeconds * 1000L
        assertTrue(kotlin.math.abs(alarm!!.triggerAtTime - expected) <= 1000L)
        assertEquals(0, db.getAllStudySessions().size)
    }

    @Test
    fun `reconcile logs one accurate session when timer elapsed while closed`() {
        val now = System.currentTimeMillis()
        val startedAt = now - 40 * 60 * 1000L
        prefs.saveActiveTimer(runningTimer(startedAt))

        val (restored, completion) = TimerStateManager.reconcile(context, now)

        assertNotNull(completion)
        assertEquals(25, completion!!.loggedSession?.durationMinutes)
        assertEquals("Algorithms", completion.loggedSession?.subject)
        assertFalse(restored.isRunning)
        assertNull(prefs.getActiveTimer())
        assertEquals(1, db.getAllStudySessions().size)

        // A second reconcile or a late alarm broadcast must not duplicate the session.
        TimerStateManager.reconcile(context, now)
        TimerAlarmReceiver().onReceive(context, Intent("com.vedantawachar22.studyflow.ACTION_TIMER_ALARM"))
        assertEquals(1, db.getAllStudySessions().size)
    }

    @Test
    fun `complete is idempotent between ticker and alarm receiver`() {
        val now = System.currentTimeMillis()
        prefs.saveActiveTimer(runningTimer(now - 25 * 60 * 1000L))

        val first = TimerStateManager.complete(context, now)
        val second = TimerStateManager.complete(context, now)
        TimerAlarmReceiver().onReceive(context, Intent("com.vedantawachar22.studyflow.ACTION_TIMER_ALARM"))

        assertNotNull(first)
        assertNull(second)
        assertEquals(1, db.getAllStudySessions().size)
    }

    @Test
    fun `paused timer is not re-armed on startup`() {
        val paused = runningTimer(System.currentTimeMillis() - 60 * 1000L).copy(isPaused = true)
        prefs.saveActiveTimer(paused)

        val (restored, completion) = TimerStateManager.reconcile(context)

        assertNull(completion)
        assertTrue(restored.isPaused)
        assertEquals(
            emptyList<Any>(),
            Shadows.shadowOf(context.getSystemService(Context.ALARM_SERVICE) as android.app.AlarmManager)
                .scheduledAlarms
        )
    }

    @Test
    fun `timer settings survive stopping and clearing the active timer`() {
        prefs.saveTimerSettings(TimerSettings(isFocus = false, subject = "Networks", focusMinutes = 45, breakMinutes = 10))
        prefs.saveActiveTimer(
            runningTimer(System.currentTimeMillis()).copy(
                isFocus = false,
                subject = "Networks",
                focusMinutes = 45,
                breakMinutes = 10
            )
        )
        prefs.saveActiveTimer(null)

        assertEquals(
            TimerSettings(isFocus = false, subject = "Networks", focusMinutes = 45, breakMinutes = 10),
            prefs.getTimerSettings()
        )
        assertNull(prefs.getActiveTimer())
    }
}
