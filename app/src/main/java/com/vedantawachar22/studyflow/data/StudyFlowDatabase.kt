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
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Future migrations go here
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

    companion object {
        private const val DB_NAME = "studyflow.db"
        private const val DB_VERSION = 1
        private const val TABLE_TASKS = "tasks"
        private const val TABLE_CLASSES = "classes"
        private const val TABLE_STUDY_SESSIONS = "study_sessions"
    }
}
