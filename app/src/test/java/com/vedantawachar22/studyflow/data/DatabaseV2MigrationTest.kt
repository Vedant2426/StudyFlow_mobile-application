package com.vedantawachar22.studyflow.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DatabaseV2MigrationTest {

    private lateinit var context: Context
    private lateinit var db: StudyFlowDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(StudyFlowDatabase.DB_NAME)
        db = StudyFlowDatabase(context)
    }

    /** Exact v1 schema from baseline commit 0cb5e6b, used to seed an authentic populated v1 DB. */
    private class V1Database(context: Context) :
        SQLiteOpenHelper(context, StudyFlowDatabase.DB_NAME, null, 1) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE tasks (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    title TEXT NOT NULL,
                    subject TEXT NOT NULL,
                    details TEXT NOT NULL DEFAULT '',
                    due_date TEXT NOT NULL,
                    completed INTEGER NOT NULL DEFAULT 0,
                    priority TEXT NOT NULL DEFAULT 'MEDIUM',
                    created_at INTEGER NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE classes (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    subject TEXT NOT NULL,
                    days TEXT NOT NULL,
                    start_time TEXT NOT NULL,
                    end_time TEXT,
                    room TEXT NOT NULL DEFAULT '',
                    batch TEXT NOT NULL DEFAULT '',
                    alarm_enabled INTEGER NOT NULL DEFAULT 1
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE study_sessions (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    subject TEXT NOT NULL,
                    start_time_ms INTEGER NOT NULL,
                    end_time_ms INTEGER NOT NULL,
                    duration_minutes INTEGER NOT NULL
                )
                """.trimIndent()
            )
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }

    private fun seedV1(): V1Database {
        val v1 = V1Database(context)
        val writable = v1.writableDatabase
        writable.execSQL(
            "INSERT INTO tasks (id, title, subject, details, due_date, completed, priority, created_at) " +
                "VALUES (11, 'Lab report', 'OS', 'Write up', '2026-12-30', 0, 'HIGH', 1000), " +
                "(12, 'Quiz prep', 'Algorithms', '', '2026-12-29', 1, 'MEDIUM', 2000)"
        )
        writable.execSQL(
            "INSERT INTO classes (id, subject, days, start_time, end_time, room, batch, alarm_enabled) " +
                "VALUES (21, 'Operating Systems', '1,3', '09:00', '10:00', 'A101', 'CS-A', 1), " +
                "(22, 'Networks', '2,4', '11:00', NULL, 'B202', 'CS-B', 0)"
        )
        writable.execSQL(
            "INSERT INTO study_sessions (id, subject, start_time_ms, end_time_ms, duration_minutes) " +
                "VALUES (31, 'OS', 10000, 61000, 1), (32, 'Algorithms', 20000, 80000, 1)"
        )
        writable.close()
        return v1
    }

    private fun tableNames(database: SQLiteDatabase): Set<String> {
        val names = mutableSetOf<String>()
        database.rawQuery("SELECT name FROM sqlite_master WHERE type = 'table'", null).use { c ->
            while (c.moveToNext()) names.add(c.getString(0))
        }
        return names
    }

    private fun insertSeedTask(title: String, subject: String, dueDate: String, createdAt: Long) {
        val values = ContentValues().apply {
            put("title", title)
            put("subject", subject)
            put("details", "")
            put("due_date", dueDate)
            put("completed", 0)
            put("priority", "MEDIUM")
            put("created_at", createdAt)
        }
        db.writableDatabase.insert("tasks", null, values)
    }

    @Test
    fun `upgrade from populated v1 preserves every task class and study session and adds v2 tables`() {
        val v1 = seedV1()
        assertEquals(1, v1.readableDatabase.version)
        v1.close()

        val upgraded = StudyFlowDatabase(context)
        val readable = upgraded.readableDatabase
        assertEquals(2, readable.version)
        assertTrue(tableNames(readable).containsAll(listOf("tasks", "classes", "study_sessions")))
        assertTrue(tableNames(readable).containsAll(listOf("projects", "achievements", "work_sessions")))

        val tasks = upgraded.getAllTasks()
        assertEquals(2, tasks.size)
        assertEquals(listOf(12L, 11L), tasks.map { it.id })
        assertEquals("Lab report", tasks.first { it.id == 11L }.title)
        assertEquals("OS", tasks.first { it.id == 11L }.subject)
        assertEquals("2026-12-30", tasks.first { it.id == 11L }.dueDate)
        assertEquals(TaskPriority.HIGH, tasks.first { it.id == 11L }.priority)
        assertTrue(tasks.first { it.id == 12L }.completed)

        val classes = upgraded.getAllClasses()
        assertEquals(2, classes.size)
        assertEquals(listOf(21L, 22L), classes.map { it.id })
        assertEquals(listOf(1, 3), classes.first { it.id == 21L }.days)
        assertEquals("Operating Systems", classes.first { it.id == 21L }.subject)
        assertEquals("A101", classes.first { it.id == 21L }.room)
        assertNull(classes.first { it.id == 22L }.endTime)
        assertFalse(classes.first { it.id == 22L }.alarmEnabled)

        val studySessions = upgraded.getAllStudySessions()
        assertEquals(2, studySessions.size)
        assertEquals(listOf(32L, 31L), studySessions.map { it.id })
        assertEquals("OS", studySessions.first { it.id == 31L }.subject)
        assertEquals(10000L, studySessions.first { it.id == 31L }.startTimeMillis)
        assertEquals(61000L, studySessions.first { it.id == 31L }.endTimeMillis)
        assertEquals(1, studySessions.first { it.id == 32L }.durationMinutes)

        // v2 records can link cleanly to the upgraded database with no FK violations.
        val repo = StudyFlowRepository(context)
        val projectId = repo.addProject(Project(name = "V2gether"))
        repo.addAchievement(Achievement(projectId = projectId, title = "Shipped beta"))
        repo.logWorkSession(
            WorkSession(projectId = projectId, startedAtMs = 100L, endedAtMs = 6100L, durationMinutes = 1)
        )
        readable.rawQuery("PRAGMA foreign_key_check", null).use { c ->
            assertFalse("foreign_key_check found violations", c.moveToFirst())
        }

        insertSeedTask("After upgrade", "Networks", "2026-12-31", 3000L)
        assertEquals(3, upgraded.getAllTasks().size)
    }

    @Test
    fun `fresh v2 database creates all tables and defaults new records to private drafts`() {
        assertTrue(tableNames(db.readableDatabase).containsAll(listOf("projects", "achievements", "work_sessions")))

        val repo = StudyFlowRepository(context)
        val projectId = repo.addProject(
            Project(
                name = "V2gether",
                summary = "Study companion",
                stack = "Kotlin, Compose",
                contribution = "Android client",
                githubUrl = "https://github.com/Vedant2426/v2gether",
                liveUrl = "",
                privateNotes = "Do not share this note",
                blocker = "Audio stuck on emulator",
                blockerAudioPath = "/data/user/0/app/files/blocker.m4a",
                nextAction = "Run instrumented test"
            )
        )
        val project = repo.getProject(projectId)!!
        assertTrue(project.isPrivateDraft)
        assertFalse(project.isArchived)
        assertEquals("", project.liveUrl)
        assertEquals("Do not share this note", project.privateNotes)
        assertEquals("Audio stuck on emulator", project.blocker)
        assertEquals("Run instrumented test", project.nextAction)
        assertEquals(projectId, project.id)
        assertTrue(project.createdAt > 0L)

        val publicFields = project.portfolioFields().toString()
        assertFalse(publicFields.contains("Do not share this note"))
        assertFalse(publicFields.contains("Audio stuck on emulator"))
        assertFalse(publicFields.contains("Run instrumented test"))
        assertFalse(publicFields.contains("blocker.m4a"))
        assertTrue(publicFields.contains("V2gether"))
        assertTrue(publicFields.contains("Kotlin, Compose"))

        val achievementId = repo.addAchievement(Achievement(projectId = projectId, title = "Offline mode works"))
        assertTrue(repo.getAchievementsForProject(projectId).single().isPrivateDraft)
        assertEquals(achievementId, repo.getAchievementsForProject(projectId).single().id)

        assertEquals(listOf(project), repo.projects.value)
        assertEquals(1, repo.achievements.value.size)
    }

    @Test
    fun `rename and archive preserve linked achievements and work sessions and continue project`() {
        val repo = StudyFlowRepository(context)
        val projectId = repo.addProject(
            Project(name = "V2gether", blocker = "Mic permission", nextAction = "Add audio note")
        )
        val achievementId = repo.addAchievement(Achievement(projectId = projectId, title = "First prototype"))
        val sessionId = repo.logWorkSession(
            WorkSession(
                projectId = projectId,
                startedAtMs = 1_000L,
                endedAtMs = 61_000L,
                durationMinutes = 1,
                note = "Wired recorder"
            )
        )

        val initial = repo.continueProject()!!
        assertEquals(projectId, initial.project.id)
        assertEquals(sessionId, initial.lastSession?.id)
        assertEquals(1, initial.sessionCount)
        assertEquals("Mic permission", initial.project.blocker)
        assertEquals("Add audio note", initial.project.nextAction)

        repo.renameProject(projectId, "V2gether App")
        val renamed = repo.getProject(projectId)!!
        assertEquals("V2gether App", renamed.name)
        assertEquals("Mic permission", renamed.blocker)
        assertEquals("Add audio note", renamed.nextAction)
        assertEquals(listOf(achievementId), repo.getAchievementsForProject(projectId).map { it.id })
        assertEquals(listOf(sessionId), repo.getWorkSessionsForProject(projectId).map { it.id })
        assertEquals("V2gether App", repo.continueProject()!!.project.name)
        assertEquals("First prototype", repo.getAchievementsForProject(projectId).single().title)
        assertEquals("Wired recorder", repo.getWorkSessionsForProject(projectId).single().note)

        repo.setProjectArchived(projectId, archived = true)
        assertTrue(repo.getProject(projectId)!!.isArchived)
        assertEquals(listOf(achievementId), repo.getAchievementsForProject(projectId).map { it.id })
        assertEquals(listOf(sessionId), repo.getWorkSessionsForProject(projectId).map { it.id })
        assertNull(repo.continueProject())
        assertTrue(repo.searchProjects("V2gether").isEmpty())
        assertEquals(listOf(projectId), repo.searchProjects("V2gether", includeArchived = true).map { it.id })

        repo.setProjectArchived(projectId, archived = false)
        assertEquals(projectId, repo.continueProject()!!.project.id)
        assertEquals(1, repo.continueProject()!!.sessionCount)
    }

    @Test
    fun `continue project chooses most recent work session and search escapes wildcard characters`() {
        val repo = StudyFlowRepository(context)
        val alpha = repo.addProject(Project(name = "Alpha", summary = "First"))
        val beta = repo.addProject(Project(name = "Beta", summary = "Second"))
        repo.logWorkSession(WorkSession(projectId = alpha, startedAtMs = 100L, endedAtMs = 100L, durationMinutes = 0))
        repo.logWorkSession(WorkSession(projectId = beta, startedAtMs = 500L, endedAtMs = 600L, durationMinutes = 0))

        assertEquals(beta, repo.continueProject()!!.project.id)
        assertEquals(listOf(beta), repo.searchProjects("Sec").map { it.id })
        assertTrue(repo.searchProjects("%").isEmpty())
    }
}
