package com.vedantawachar22.studyflow.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class StudyFlowDatabase(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_TASKS (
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
            CREATE TABLE $TABLE_CLASSES (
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
            CREATE TABLE $TABLE_STUDY_SESSIONS (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                subject TEXT NOT NULL,
                start_time_ms INTEGER NOT NULL,
                end_time_ms INTEGER NOT NULL,
                duration_minutes INTEGER NOT NULL
            )
            """.trimIndent()
        )
        createWorkspaceTables(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Additive migrations only: v1 tables (tasks, classes, study_sessions) are never altered or dropped.
        if (oldVersion < 2) {
            createWorkspaceTables(db)
        }
    }

    private fun createWorkspaceTables(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_PROJECTS (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                summary TEXT NOT NULL DEFAULT '',
                stack TEXT NOT NULL DEFAULT '',
                contribution TEXT NOT NULL DEFAULT '',
                github_url TEXT NOT NULL DEFAULT '',
                live_url TEXT NOT NULL DEFAULT '',
                private_notes TEXT NOT NULL DEFAULT '',
                blocker TEXT NOT NULL DEFAULT '',
                blocker_audio_path TEXT NOT NULL DEFAULT '',
                next_action TEXT NOT NULL DEFAULT '',
                is_private_draft INTEGER NOT NULL DEFAULT 1,
                is_archived INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_ACHIEVEMENTS (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                project_id INTEGER NOT NULL REFERENCES $TABLE_PROJECTS(id) ON DELETE RESTRICT,
                title TEXT NOT NULL,
                details TEXT NOT NULL DEFAULT '',
                achieved_at INTEGER NOT NULL,
                is_private_draft INTEGER NOT NULL DEFAULT 1,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE INDEX IF NOT EXISTS idx_achievements_project_id
                ON $TABLE_ACHIEVEMENTS(project_id)
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_WORK_SESSIONS (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                project_id INTEGER NOT NULL REFERENCES $TABLE_PROJECTS(id) ON DELETE RESTRICT,
                started_at_ms INTEGER NOT NULL,
                ended_at_ms INTEGER NOT NULL,
                duration_minutes INTEGER NOT NULL,
                note TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE INDEX IF NOT EXISTS idx_work_sessions_project_started
                ON $TABLE_WORK_SESSIONS(project_id, started_at_ms DESC)
            """.trimIndent()
        )
    }

    // ---- Tasks ----

    fun getAllTasks(): List<TaskItem> {
        val list = mutableListOf<TaskItem>()
        readableDatabase.query(TABLE_TASKS, null, null, null, null, null, "created_at DESC").use { c ->
            while (c.moveToNext()) {
                list.add(
                    TaskItem(
                        id = c.getLong(c.getColumnIndexOrThrow("id")),
                        title = c.getString(c.getColumnIndexOrThrow("title")),
                        subject = c.getString(c.getColumnIndexOrThrow("subject")),
                        details = c.getString(c.getColumnIndexOrThrow("details")),
                        dueDate = c.getString(c.getColumnIndexOrThrow("due_date")),
                        completed = c.getInt(c.getColumnIndexOrThrow("completed")) == 1,
                        priority = TaskPriority.fromString(c.getString(c.getColumnIndexOrThrow("priority"))),
                        createdAt = c.getLong(c.getColumnIndexOrThrow("created_at"))
                    )
                )
            }
        }
        return list
    }

    fun insertTask(task: TaskItem): Long {
        val values = ContentValues().apply {
            put("title", task.title.trim())
            put("subject", task.subject.trim())
            put("details", task.details.trim())
            put("due_date", task.dueDate)
            put("completed", if (task.completed) 1 else 0)
            put("priority", task.priority.name)
            put("created_at", task.createdAt)
        }
        return writableDatabase.insert(TABLE_TASKS, null, values)
    }

    fun updateTask(task: TaskItem) {
        val values = ContentValues().apply {
            put("title", task.title.trim())
            put("subject", task.subject.trim())
            put("details", task.details.trim())
            put("due_date", task.dueDate)
            put("completed", if (task.completed) 1 else 0)
            put("priority", task.priority.name)
        }
        writableDatabase.update(TABLE_TASKS, values, "id = ?", arrayOf(task.id.toString()))
    }

    fun deleteTask(id: Long) {
        writableDatabase.delete(TABLE_TASKS, "id = ?", arrayOf(id.toString()))
    }

    // ---- Classes ----

    fun getAllClasses(): List<ClassSession> {
        val list = mutableListOf<ClassSession>()
        readableDatabase.query(TABLE_CLASSES, null, null, null, null, null, "start_time ASC").use { c ->
            while (c.moveToNext()) {
                val daysStr = c.getString(c.getColumnIndexOrThrow("days"))
                val days = daysStr.split(",").mapNotNull { it.trim().toIntOrNull() }.filter { it in 1..7 }.distinct().sorted()
                val endIdx = c.getColumnIndexOrThrow("end_time")
                list.add(
                    ClassSession(
                        id = c.getLong(c.getColumnIndexOrThrow("id")),
                        subject = c.getString(c.getColumnIndexOrThrow("subject")),
                        days = days,
                        startTime = c.getString(c.getColumnIndexOrThrow("start_time")),
                        endTime = if (c.isNull(endIdx)) null else c.getString(endIdx),
                        room = c.getString(c.getColumnIndexOrThrow("room")),
                        batch = c.getString(c.getColumnIndexOrThrow("batch")),
                        alarmEnabled = c.getInt(c.getColumnIndexOrThrow("alarm_enabled")) == 1
                    )
                )
            }
        }
        return list
    }

    fun insertClass(cls: ClassSession): Long =
        writableDatabase.insert(TABLE_CLASSES, null, classValues(cls))

    /**
     * Inserts all classes in one transaction. Returns null (rolling back every insert)
     * if any row fails, so partial imports never reach the database.
     */
    fun insertClassesBatch(classes: List<ClassSession>): List<Long>? {
        val ids = mutableListOf<Long>()
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (cls in classes) {
                val id = db.insert(TABLE_CLASSES, null, classValues(cls))
                if (id < 0L) return null
                ids.add(id)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return ids
    }

    /**
     * Atomically swaps the whole timetable. If any insert fails, the transaction rolls
     * back and every previously saved class remains intact with its original ID.
     */
    fun replaceClasses(classes: List<ClassSession>): List<Long>? {
        val ids = mutableListOf<Long>()
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete(TABLE_CLASSES, null, null)
            for (cls in classes) {
                val id = db.insert(TABLE_CLASSES, null, classValues(cls))
                if (id < 0L) return null
                ids.add(id)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return ids
    }

    private fun classValues(cls: ClassSession): ContentValues = ContentValues().apply {
        put("subject", cls.subject.trim())
        put("days", cls.days.distinct().sorted().joinToString(","))
        put("start_time", cls.startTime.trim())
        if (cls.endTime.isNullOrBlank()) putNull("end_time") else put("end_time", cls.endTime.trim())
        put("room", cls.room.trim())
        put("batch", cls.batch.trim())
        put("alarm_enabled", if (cls.alarmEnabled) 1 else 0)
    }

    fun updateClass(cls: ClassSession) {
        writableDatabase.update(TABLE_CLASSES, classValues(cls), "id = ?", arrayOf(cls.id.toString()))
    }

    fun deleteClass(id: Long) {
        writableDatabase.delete(TABLE_CLASSES, "id = ?", arrayOf(id.toString()))
    }

    fun clearAllClasses() {
        writableDatabase.delete(TABLE_CLASSES, null, null)
    }

    // ---- Study sessions ----

    fun getAllStudySessions(): List<StudySession> {
        val list = mutableListOf<StudySession>()
        readableDatabase.query(TABLE_STUDY_SESSIONS, null, null, null, null, null, "start_time_ms DESC").use { c ->
            while (c.moveToNext()) {
                list.add(
                    StudySession(
                        id = c.getLong(c.getColumnIndexOrThrow("id")),
                        subject = c.getString(c.getColumnIndexOrThrow("subject")),
                        startTimeMillis = c.getLong(c.getColumnIndexOrThrow("start_time_ms")),
                        endTimeMillis = c.getLong(c.getColumnIndexOrThrow("end_time_ms")),
                        durationMinutes = c.getInt(c.getColumnIndexOrThrow("duration_minutes"))
                    )
                )
            }
        }
        return list
    }

    fun insertStudySession(session: StudySession): Long {
        val values = ContentValues().apply {
            put("subject", session.subject.trim())
            put("start_time_ms", session.startTimeMillis)
            put("end_time_ms", session.endTimeMillis)
            put("duration_minutes", session.durationMinutes)
        }
        return writableDatabase.insert(TABLE_STUDY_SESSIONS, null, values)
    }

    fun deleteStudySession(id: Long) {
        writableDatabase.delete(TABLE_STUDY_SESSIONS, "id = ?", arrayOf(id.toString()))
    }

    /** Deletes exactly the given session IDs in a single transaction (chunked for SQLite's variable limit). */
    fun deleteStudySessions(ids: Collection<Long>) {
        if (ids.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            ids.distinct().chunked(500) { chunk ->
                val placeholders = chunk.joinToString(",") { "?" }
                val args = chunk.map { it.toString() }.toTypedArray()
                db.delete(TABLE_STUDY_SESSIONS, "id IN ($placeholders)", args)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun clearStudyHistory() {
        writableDatabase.delete(TABLE_STUDY_SESSIONS, null, null)
    }

    // ---- Projects ----

    fun getAllProjects(includeArchived: Boolean = true): List<Project> {
        val where = if (includeArchived) null else "is_archived = 0"
        val list = mutableListOf<Project>()
        readableDatabase.query(TABLE_PROJECTS, null, where, null, null, null, "updated_at DESC, id DESC").use { c ->
            while (c.moveToNext()) list.add(readProject(c))
        }
        return list
    }

    fun getProject(id: Long): Project? {
        readableDatabase.query(TABLE_PROJECTS, null, "id = ?", arrayOf(id.toString()), null, null, null).use { c ->
            return if (c.moveToFirst()) readProject(c) else null
        }
    }

    fun searchProjects(query: String, includeArchived: Boolean = false): List<Project> {
        val escaped = query.trim()
            .replace("\\", "\\\\")
            .replace("%", "\\%")
            .replace("_", "\\_")
        val clause = StringBuilder("(name LIKE ? ESCAPE '\\' OR summary LIKE ? ESCAPE '\\' OR stack LIKE ? ESCAPE '\\')")
        val pattern = "%$escaped%"
        val args = listOf(pattern, pattern, pattern)
        if (!includeArchived) clause.append(" AND is_archived = 0")
        val list = mutableListOf<Project>()
        readableDatabase.query(
            TABLE_PROJECTS,
            null,
            clause.toString(),
            args.toTypedArray(),
            null,
            null,
            "updated_at DESC, id DESC"
        ).use { c ->
            while (c.moveToNext()) list.add(readProject(c))
        }
        return list
    }

    fun insertProject(project: Project): Long {
        val now = System.currentTimeMillis()
        val values = ContentValues().apply {
            put("name", project.name.trim())
            put("summary", project.summary.trim())
            put("stack", project.stack.trim())
            put("contribution", project.contribution.trim())
            put("github_url", project.githubUrl.trim())
            put("live_url", project.liveUrl.trim())
            put("private_notes", project.privateNotes.trim())
            put("blocker", project.blocker.trim())
            put("blocker_audio_path", project.blockerAudioPath.trim())
            put("next_action", project.nextAction.trim())
            put("is_private_draft", if (project.isPrivateDraft) 1 else 0)
            put("is_archived", if (project.isArchived) 1 else 0)
            put("created_at", if (project.createdAt > 0L) project.createdAt else now)
            put("updated_at", if (project.updatedAt > 0L) project.updatedAt else now)
        }
        return writableDatabase.insert(TABLE_PROJECTS, null, values)
    }

    /** Updates editable fields only; never touches ID, archive state, created_at, or linked records. */
    fun updateProject(project: Project) {
        val values = ContentValues().apply {
            put("name", project.name.trim())
            put("summary", project.summary.trim())
            put("stack", project.stack.trim())
            put("contribution", project.contribution.trim())
            put("github_url", project.githubUrl.trim())
            put("live_url", project.liveUrl.trim())
            put("private_notes", project.privateNotes.trim())
            put("blocker", project.blocker.trim())
            put("blocker_audio_path", project.blockerAudioPath.trim())
            put("next_action", project.nextAction.trim())
            put("is_private_draft", if (project.isPrivateDraft) 1 else 0)
            put("updated_at", System.currentTimeMillis())
        }
        writableDatabase.update(TABLE_PROJECTS, values, "id = ?", arrayOf(project.id.toString()))
    }

    /** Naming-only update: preserves archive state, timestamps of links, and all linked records. */
    fun renameProject(id: Long, newName: String) {
        val values = ContentValues().apply {
            put("name", newName.trim())
            put("updated_at", System.currentTimeMillis())
        }
        writableDatabase.update(TABLE_PROJECTS, values, "id = ?", arrayOf(id.toString()))
    }

    /** Archive/unarchive only; linked achievements and work sessions are never deleted. */
    fun setProjectArchived(id: Long, archived: Boolean) {
        val values = ContentValues().apply {
            put("is_archived", if (archived) 1 else 0)
            put("updated_at", System.currentTimeMillis())
        }
        writableDatabase.update(TABLE_PROJECTS, values, "id = ?", arrayOf(id.toString()))
    }

    private fun readProject(c: android.database.Cursor): Project = Project(
        id = c.getLong(c.getColumnIndexOrThrow("id")),
        name = c.getString(c.getColumnIndexOrThrow("name")),
        summary = c.getString(c.getColumnIndexOrThrow("summary")),
        stack = c.getString(c.getColumnIndexOrThrow("stack")),
        contribution = c.getString(c.getColumnIndexOrThrow("contribution")),
        githubUrl = c.getString(c.getColumnIndexOrThrow("github_url")),
        liveUrl = c.getString(c.getColumnIndexOrThrow("live_url")),
        privateNotes = c.getString(c.getColumnIndexOrThrow("private_notes")),
        blocker = c.getString(c.getColumnIndexOrThrow("blocker")),
        blockerAudioPath = c.getString(c.getColumnIndexOrThrow("blocker_audio_path")),
        nextAction = c.getString(c.getColumnIndexOrThrow("next_action")),
        isPrivateDraft = c.getInt(c.getColumnIndexOrThrow("is_private_draft")) == 1,
        isArchived = c.getInt(c.getColumnIndexOrThrow("is_archived")) == 1,
        createdAt = c.getLong(c.getColumnIndexOrThrow("created_at")),
        updatedAt = c.getLong(c.getColumnIndexOrThrow("updated_at"))
    )

    // ---- Achievements ----

    fun getAllAchievements(projectId: Long? = null): List<Achievement> {
        val where = if (projectId == null) null else "project_id = ?"
        val args = if (projectId == null) null else arrayOf(projectId.toString())
        val list = mutableListOf<Achievement>()
        readableDatabase.query(TABLE_ACHIEVEMENTS, null, where, args, null, null, "achieved_at DESC, id DESC").use { c ->
            while (c.moveToNext()) list.add(readAchievement(c))
        }
        return list
    }

    fun insertAchievement(achievement: Achievement): Long {
        val now = System.currentTimeMillis()
        val values = ContentValues().apply {
            put("project_id", achievement.projectId)
            put("title", achievement.title.trim())
            put("details", achievement.details.trim())
            put("achieved_at", if (achievement.achievedAt > 0L) achievement.achievedAt else now)
            put("is_private_draft", if (achievement.isPrivateDraft) 1 else 0)
            put("created_at", if (achievement.createdAt > 0L) achievement.createdAt else now)
            put("updated_at", if (achievement.updatedAt > 0L) achievement.updatedAt else now)
        }
        return writableDatabase.insert(TABLE_ACHIEVEMENTS, null, values)
    }

    fun updateAchievement(achievement: Achievement) {
        val values = ContentValues().apply {
            put("title", achievement.title.trim())
            put("details", achievement.details.trim())
            put("achieved_at", achievement.achievedAt)
            put("is_private_draft", if (achievement.isPrivateDraft) 1 else 0)
            put("updated_at", System.currentTimeMillis())
        }
        writableDatabase.update(TABLE_ACHIEVEMENTS, values, "id = ?", arrayOf(achievement.id.toString()))
    }

    fun deleteAchievement(id: Long) {
        writableDatabase.delete(TABLE_ACHIEVEMENTS, "id = ?", arrayOf(id.toString()))
    }

    private fun readAchievement(c: android.database.Cursor): Achievement = Achievement(
        id = c.getLong(c.getColumnIndexOrThrow("id")),
        projectId = c.getLong(c.getColumnIndexOrThrow("project_id")),
        title = c.getString(c.getColumnIndexOrThrow("title")),
        details = c.getString(c.getColumnIndexOrThrow("details")),
        achievedAt = c.getLong(c.getColumnIndexOrThrow("achieved_at")),
        isPrivateDraft = c.getInt(c.getColumnIndexOrThrow("is_private_draft")) == 1,
        createdAt = c.getLong(c.getColumnIndexOrThrow("created_at")),
        updatedAt = c.getLong(c.getColumnIndexOrThrow("updated_at"))
    )

    // ---- Work sessions ----

    fun getAllWorkSessions(projectId: Long? = null): List<WorkSession> {
        val where = if (projectId == null) null else "project_id = ?"
        val args = if (projectId == null) null else arrayOf(projectId.toString())
        val list = mutableListOf<WorkSession>()
        readableDatabase.query(TABLE_WORK_SESSIONS, null, where, args, null, null, "started_at_ms DESC, id DESC").use { c ->
            while (c.moveToNext()) list.add(readWorkSession(c))
        }
        return list
    }

    fun insertWorkSession(session: WorkSession): Long {
        val values = ContentValues().apply {
            put("project_id", session.projectId)
            put("started_at_ms", session.startedAtMs)
            put("ended_at_ms", session.endedAtMs)
            put("duration_minutes", session.durationMinutes)
            put("note", session.note.trim())
            put("created_at", if (session.createdAt > 0L) session.createdAt else System.currentTimeMillis())
        }
        return writableDatabase.insert(TABLE_WORK_SESSIONS, null, values)
    }

    fun deleteWorkSession(id: Long) {
        writableDatabase.delete(TABLE_WORK_SESSIONS, "id = ?", arrayOf(id.toString()))
    }

    private fun readWorkSession(c: android.database.Cursor): WorkSession = WorkSession(
        id = c.getLong(c.getColumnIndexOrThrow("id")),
        projectId = c.getLong(c.getColumnIndexOrThrow("project_id")),
        startedAtMs = c.getLong(c.getColumnIndexOrThrow("started_at_ms")),
        endedAtMs = c.getLong(c.getColumnIndexOrThrow("ended_at_ms")),
        durationMinutes = c.getInt(c.getColumnIndexOrThrow("duration_minutes")),
        note = c.getString(c.getColumnIndexOrThrow("note")),
        createdAt = c.getLong(c.getColumnIndexOrThrow("created_at"))
    )

    companion object {
        const val DB_NAME = "studyflow.db"
        const val DB_VERSION = 2
        private const val TABLE_TASKS = "tasks"
        private const val TABLE_CLASSES = "classes"
        private const val TABLE_STUDY_SESSIONS = "study_sessions"
        private const val TABLE_PROJECTS = "projects"
        private const val TABLE_ACHIEVEMENTS = "achievements"
        private const val TABLE_WORK_SESSIONS = "work_sessions"
    }
}
