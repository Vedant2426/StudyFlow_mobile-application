package com.vedantawachar22.studyflow.ui.screens

import android.content.Intent
import android.os.Looper
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import com.vedantawachar22.studyflow.StudyFlowApp
import com.vedantawachar22.studyflow.alarm.TimerAlarmReceiver
import com.vedantawachar22.studyflow.data.ActiveTimerState
import com.vedantawachar22.studyflow.data.ClassSession
import com.vedantawachar22.studyflow.data.PreferencesStore
import com.vedantawachar22.studyflow.data.StudyFlowDatabase
import com.vedantawachar22.studyflow.data.StudySession
import com.vedantawachar22.studyflow.data.TaskItem
import com.vedantawachar22.studyflow.ui.StudyFlowViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(application = StudyFlowApp::class, sdk = [36])
class DeleteConfirmationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: StudyFlowApp
    private lateinit var db: StudyFlowDatabase
    private lateinit var vm: StudyFlowViewModel

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        db = StudyFlowDatabase(app)
        vm = StudyFlowViewModel(app)
        vm.clearStudyHistory()
        vm.classes.value.forEach { vm.deleteClass(it) }
        vm.tasks.value.forEach { vm.deleteTask(it.id) }
        idle()
    }

    private fun idle() {
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        composeRule.waitForIdle()
    }

    private fun scrollToBottom() {
        repeat(4) {
            composeRule.onRoot().performTouchInput {
                swipeUp(startY = bottom * 0.9f, endY = bottom * 0.1f, durationMillis = 100)
            }
            idle()
        }
    }

    private fun render(content: @androidx.compose.runtime.Composable () -> Unit) {
        composeRule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides ActiveLifecycleOwner) {
                content()
            }
        }
        idle()
    }

    private object ActiveLifecycleOwner : LifecycleOwner {
        private val registry = LifecycleRegistry(this).apply {
            currentState = Lifecycle.State.RESUMED
        }
        override val lifecycle: Lifecycle = registry
    }

    private fun studySession(subject: String) = StudySession(
        subject = subject,
        startTimeMillis = 1_000L,
        endTimeMillis = 61_000L,
        durationMinutes = 1
    )

    private fun task(title: String) = TaskItem(
        title = title,
        subject = "OS",
        dueDate = LocalDate.now().toString()
    )

    private fun cls(subject: String, day: Int) = ClassSession(
        subject = subject,
        days = listOf(day),
        startTime = "09:00",
        endTime = "10:00"
    )

    @Test
    fun `clear all study history cancel preserves and confirm deletes only all stated sessions`() {
        app.repository.addStudySession(studySession("Algorithms"))
        app.repository.addStudySession(studySession("Networks"))
        assertEquals(2, db.getAllStudySessions().size)
        assertEquals(2, vm.studySessions.value.size)
        render { StudyScreen(vm) }
        scrollToBottom()
        composeRule.onNodeWithText("Recent Sessions").assertIsDisplayed()

        composeRule.onNodeWithText("Clear all").performClick()
        composeRule.onNodeWithText(
            "This permanently deletes all 2 study sessions shown when you opened this dialog. This cannot be undone."
        ).assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").performClick()
        idle()
        assertEquals(2, db.getAllStudySessions().size)

        composeRule.onNodeWithText("Clear all").performClick()
        composeRule.onNodeWithText("Delete 2").performClick()
        idle()
        assertTrue(db.getAllStudySessions().isEmpty())
        assertEquals(0, db.getAllTasks().size)
        assertEquals(0, db.getAllClasses().size)
    }

    @Test
    fun `clear all deletes only captured sessions when a timer saves another while the dialog is open`() {
        app.repository.addStudySession(studySession("Algorithms"))
        app.repository.addStudySession(studySession("Networks"))
        PreferencesStore(app).saveActiveTimer(
            ActiveTimerState(
                isFocus = true,
                isRunning = false,
                isPaused = false,
                subject = "Timer Session",
                focusMinutes = 25,
                breakMinutes = 5,
                totalSeconds = 2,
                remainingSeconds = 2,
                endsAtMillis = 0L,
                startedAtMillis = 0L
            )
        )
        val timedVm = StudyFlowViewModel(app)
        render { StudyScreen(timedVm) }
        scrollToBottom()

        composeRule.onNodeWithText("Clear all").performClick()
        composeRule.onNodeWithText(
            "This permanently deletes all 2 study sessions shown when you opened this dialog. This cannot be undone."
        ).assertIsDisplayed()

        // A 2-second focus timer finishes while the confirmation is open.
        val now = System.currentTimeMillis()
        PreferencesStore(app).saveActiveTimer(
            timedVm.timer.value.copy(
                isRunning = true,
                isPaused = false,
                totalSeconds = 2,
                remainingSeconds = 0,
                startedAtMillis = now - 3_000L,
                endsAtMillis = now - 1_000L
            )
        )
        TimerAlarmReceiver().onReceive(app, Intent("com.vedantawachar22.studyflow.ACTION_TIMER_ALARM"))
        idle()
        assertEquals(3, db.getAllStudySessions().size)
        assertEquals(3, timedVm.studySessions.value.size)

        // "Delete 2" must remove only the two sessions covered by the dialog.
        composeRule.onNodeWithText("Delete 2").performClick()
        idle()
        assertEquals(listOf("Timer Session"), db.getAllStudySessions().map { it.subject })
        assertEquals(1, timedVm.studySessions.value.size)
        assertEquals(0, db.getAllTasks().size)
        assertEquals(0, db.getAllClasses().size)
    }

    @Test
    fun `single study session delete cancel preserves and confirm deletes only stated session`() {
        app.repository.addStudySession(studySession("Algorithms"))
        app.repository.addStudySession(studySession("Networks"))
        render { StudyScreen(vm) }
        scrollToBottom()

        composeRule.onAllNodesWithContentDescription("Delete session")[0].performClick()
        composeRule.onNodeWithText(
            "This permanently deletes \"Algorithms\" (1m). This cannot be undone."
        ).assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").performClick()
        idle()
        assertEquals(2, db.getAllStudySessions().size)

        composeRule.onAllNodesWithContentDescription("Delete session")[0].performClick()
        composeRule.onNodeWithText("Delete").performClick()
        idle()
        assertEquals(listOf("Networks"), db.getAllStudySessions().map { it.subject })
    }

    @Test
    fun `task delete cancel preserves and confirm deletes only stated task`() {
        vm.addTask(task("Lab report"))
        vm.addTask(task("Quiz prep"))
        render { TasksScreen(vm) }

        val labText = "This permanently deletes \"Lab report\". This cannot be undone."
        val quizText = "This permanently deletes \"Quiz prep\". This cannot be undone."
        composeRule.onAllNodesWithContentDescription("Delete task")[0].performClick()
        val (stated, remaining) = if (composeRule.onAllNodesWithText(labText).fetchSemanticsNodes().isNotEmpty()) {
            labText to "Quiz prep"
        } else {
            composeRule.onNodeWithText(quizText).assertIsDisplayed()
            quizText to "Lab report"
        }
        composeRule.onNodeWithText("Cancel").performClick()
        idle()
        assertEquals(2, db.getAllTasks().size)

        composeRule.onAllNodesWithContentDescription("Delete task")[0].performClick()
        composeRule.onNodeWithText(stated).assertIsDisplayed()
        composeRule.onNodeWithText("Delete").performClick()
        idle()
        assertEquals(listOf(remaining), db.getAllTasks().map { it.title })
        assertTrue(db.getAllStudySessions().isEmpty())
        assertTrue(db.getAllClasses().isEmpty())
    }

    @Test
    fun `class delete cancel preserves and confirm deletes only stated class`() {
        val today = LocalDate.now().dayOfWeek.value
        vm.addClass(cls("Maths", today))
        vm.addClass(cls("Physics", today))
        render { TimetableScreen(vm, onOpenImporter = {}) }

        composeRule.onAllNodesWithContentDescription("Delete class")[0].performClick()
        composeRule.onNodeWithText("Delete class?").assertIsDisplayed()
        composeRule.onNodeWithText("Delete").assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").performClick()
        idle()
        assertEquals(2, db.getAllClasses().size)

        composeRule.onAllNodesWithContentDescription("Delete class")[0].performClick()
        composeRule.onNodeWithText("Delete").performClick()
        idle()
        assertEquals(listOf("Physics"), db.getAllClasses().map { it.subject })
        assertEquals(0, db.getAllTasks().size)
        assertEquals(0, db.getAllStudySessions().size)
    }
}
