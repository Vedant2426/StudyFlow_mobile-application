package com.vedantawachar22.studyflow.data

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TimetableImportRegressionTest {

    private lateinit var context: android.content.Context
    private lateinit var db: StudyFlowDatabase
    private lateinit var repo: StudyFlowRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = StudyFlowDatabase(context)
        repo = StudyFlowRepository(context)
    }

    private fun validClass(subject: String = "Maths") = ClassSession(
        subject = subject,
        days = listOf(1, 3),
        startTime = "09:00",
        endTime = "10:00",
        batch = "CS-A"
    )

    @Test
    fun `replace import saves valid rows skips invalid rows and keeps tasks and history`() {
        val task = TaskItem(title = "Submit lab", subject = "OS", dueDate = "2026-12-30")
        val session = StudySession(
            subject = "OS",
            startTimeMillis = 1_000L,
            endTimeMillis = 61_000L,
            durationMinutes = 1
        )
        repo.addTask(task)
        repo.addStudySession(session)
        repo.importClasses(listOf(validClass("Old")), replaceExisting = false)

        val result = repo.importClasses(
            listOf(validClass("New"), validClass("Bad").copy(startTime = "99:99")),
            replaceExisting = true
        )

        assertTrue(result.success)
        assertEquals(1, result.savedCount)
        assertEquals(1, result.skippedCount)
        assertEquals(1, result.replacedCount)
        assertEquals(listOf("New"), db.getAllClasses().map { it.subject })
        assertEquals(listOf(task.title), db.getAllTasks().map { it.title })
        val savedSessions = db.getAllStudySessions()
        assertEquals(1, savedSessions.size)
        assertEquals(session.subject, savedSessions[0].subject)
        assertEquals(session.durationMinutes, savedSessions[0].durationMinutes)
    }

    @Test
    fun `all invalid replace import leaves existing classes and their ids untouched`() {
        repo.importClasses(listOf(validClass("Kept")), replaceExisting = false)
        val before = db.getAllClasses()

        val result = repo.importClasses(
            listOf(validClass("Broken").copy(days = emptyList())),
            replaceExisting = true
        )

        assertFalse(result.success)
        assertEquals(1, result.skippedCount)
        assertEquals(before, db.getAllClasses())
    }

    @Test
    fun `replaceClasses inserts every row atomically with positive ids`() {
        val ids = db.replaceClasses(listOf(validClass("A"), validClass("B"), validClass("C")))
        assertEquals(3, ids?.size)
        assertTrue(ids!!.all { it > 0L })
        assertEquals(listOf("A", "B", "C"), db.getAllClasses().map { it.subject })
    }
}
