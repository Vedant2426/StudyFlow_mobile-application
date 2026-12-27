package com.vedantawachar22.studyflow.data

import android.content.Context
import com.vedantawachar22.studyflow.alarm.AlarmScheduler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ClassImportResult(
    val savedCount: Int = 0,
    val skippedCount: Int = 0,
    val replacedCount: Int = 0,
    val success: Boolean = true
)

class StudyFlowRepository(context: Context) {
    private val appContext = context.applicationContext
    private val db = StudyFlowDatabase(appContext)
    val prefs = PreferencesStore(appContext)

    private val _tasks = MutableStateFlow<List<TaskItem>>(emptyList())
    val tasks: StateFlow<List<TaskItem>> = _tasks.asStateFlow()

    private val _classes = MutableStateFlow<List<ClassSession>>(emptyList())
    val classes: StateFlow<List<ClassSession>> = _classes.asStateFlow()

    private val _studySessions = MutableStateFlow<List<StudySession>>(emptyList())
    val studySessions: StateFlow<List<StudySession>> = _studySessions.asStateFlow()

    private val _projects = MutableStateFlow<List<Project>>(emptyList())
    val projects: StateFlow<List<Project>> = _projects.asStateFlow()

    private val _achievements = MutableStateFlow<List<Achievement>>(emptyList())
    val achievements: StateFlow<List<Achievement>> = _achievements.asStateFlow()

    private val _workSessions = MutableStateFlow<List<WorkSession>>(emptyList())
    val workSessions: StateFlow<List<WorkSession>> = _workSessions.asStateFlow()

    private val _themeMode = MutableStateFlow(prefs.getThemeMode())
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    private val _leadMinutes = MutableStateFlow(prefs.getLeadMinutes())
    val leadMinutes: StateFlow<Int> = _leadMinutes.asStateFlow()

    init {
        reloadAll()
    }

    fun reloadAll() {
        _tasks.value = db.getAllTasks()
        _classes.value = db.getAllClasses()
        refreshStudySessions()
        refreshWorkspace()
    }

    /** Picks up sessions written directly to SQLite by the timer state manager. */
    fun refreshStudySessions() {
        _studySessions.value = db.getAllStudySessions()
    }

    private fun refreshWorkspace() {
        _projects.value = db.getAllProjects()
        _achievements.value = db.getAllAchievements()
        _workSessions.value = db.getAllWorkSessions()
    }

    // ---- Theme & Settings ----

    fun setThemeMode(mode: ThemeMode) {
        prefs.setThemeMode(mode)
        _themeMode.value = mode
    }

    fun setLeadMinutes(minutes: Int) {
        prefs.setLeadMinutes(minutes)
        _leadMinutes.value = minutes
        rescheduleAllAlarms()
    }

    // ---- Tasks ----

    fun addTask(task: TaskItem) {
        db.insertTask(task)
        _tasks.value = db.getAllTasks()
    }

    fun updateTask(task: TaskItem) {
        db.updateTask(task)
        _tasks.value = db.getAllTasks()
    }

    fun toggleTaskCompletion(task: TaskItem) {
        db.updateTask(task.copy(completed = !task.completed))
        _tasks.value = db.getAllTasks()
    }

    fun deleteTask(id: Long) {
        db.deleteTask(id)
        _tasks.value = db.getAllTasks()
    }

    // ---- Classes & Alarms ----

    fun addClass(cls: ClassSession) {
        val id = db.insertClass(cls)
        val saved = cls.copy(id = id)
        _classes.value = db.getAllClasses()
        AlarmScheduler.scheduleClassAlarms(appContext, saved, _leadMinutes.value)
    }

    fun importClasses(classesToImport: List<ClassSession>, replaceExisting: Boolean): ClassImportResult {
        val valid = classesToImport.filter { it.isValid() }
        val skipped = classesToImport.size - valid.size
        if (valid.isEmpty()) {
            return ClassImportResult(skippedCount = skipped, success = false)
        }

        val previous = if (replaceExisting) db.getAllClasses() else emptyList()
        // Persist atomically before touching alarms: any failure leaves the old
        // timetable (and its alarms) completely intact.
        val ids = if (replaceExisting) db.replaceClasses(valid) else db.insertClassesBatch(valid)
        if (ids == null || ids.size != valid.size) {
            _classes.value = db.getAllClasses()
            return ClassImportResult(skippedCount = skipped, replacedCount = previous.size, success = false)
        }

        for (old in previous) {
            AlarmScheduler.cancelClassAlarms(appContext, old)
        }
        valid.forEachIndexed { index, cls ->
            AlarmScheduler.scheduleClassAlarms(appContext, cls.copy(id = ids[index]), _leadMinutes.value)
        }
        _classes.value = db.getAllClasses()
        return ClassImportResult(
            savedCount = valid.size,
            skippedCount = skipped,
            replacedCount = previous.size,
            success = true
        )
    }

    fun updateClass(cls: ClassSession) {
        val previous = _classes.value.firstOrNull { it.id == cls.id }
        if (previous != null) {
            AlarmScheduler.cancelClassAlarms(appContext, previous)
        }
        db.updateClass(cls)
        _classes.value = db.getAllClasses()
        AlarmScheduler.scheduleClassAlarms(appContext, cls, _leadMinutes.value)
    }

    fun deleteClass(cls: ClassSession) {
        AlarmScheduler.cancelClassAlarms(appContext, cls)
        db.deleteClass(cls.id)
        _classes.value = db.getAllClasses()
    }

    fun clearAllClasses() {
        for (cls in _classes.value) {
            AlarmScheduler.cancelClassAlarms(appContext, cls)
        }
        db.clearAllClasses()
        _classes.value = emptyList()
    }

    fun rescheduleAllAlarms() {
        val lead = prefs.getLeadMinutes()
        for (cls in db.getAllClasses()) {
            AlarmScheduler.cancelClassAlarms(appContext, cls)
            if (cls.alarmEnabled) {
                AlarmScheduler.scheduleClassAlarms(appContext, cls, lead)
            }
        }
    }

    // ---- Study sessions ----

    fun addStudySession(session: StudySession) {
        if (session.durationMinutes < 1) return
        db.insertStudySession(session)
        _studySessions.value = db.getAllStudySessions()
    }

    fun deleteStudySession(id: Long) {
        db.deleteStudySession(id)
        refreshStudySessions()
    }

    fun deleteStudySessions(ids: Collection<Long>) {
        db.deleteStudySessions(ids)
        refreshStudySessions()
    }

    fun clearStudyHistory() {
        db.clearStudyHistory()
        _studySessions.value = emptyList()
    }

    // ---- Projects, achievements & work sessions ----

    fun addProject(project: Project): Long {
        val id = db.insertProject(project)
        refreshWorkspace()
        return id
    }

    fun updateProject(project: Project) {
        db.updateProject(project)
        refreshWorkspace()
    }

    fun renameProject(id: Long, newName: String) {
        db.renameProject(id, newName)
        refreshWorkspace()
    }

    fun setProjectArchived(id: Long, archived: Boolean) {
        db.setProjectArchived(id, archived)
        refreshWorkspace()
    }

    fun getProject(id: Long): Project? = db.getProject(id)

    fun searchProjects(query: String, includeArchived: Boolean = false): List<Project> =
        db.searchProjects(query, includeArchived)

    fun addAchievement(achievement: Achievement): Long {
        val id = db.insertAchievement(achievement)
        refreshWorkspace()
        return id
    }

    fun updateAchievement(achievement: Achievement) {
        db.updateAchievement(achievement)
        refreshWorkspace()
    }

    fun deleteAchievement(id: Long) {
        db.deleteAchievement(id)
        refreshWorkspace()
    }

    fun getAchievementsForProject(projectId: Long): List<Achievement> =
        db.getAllAchievements(projectId)

    fun logWorkSession(session: WorkSession): Long {
        val id = db.insertWorkSession(session)
        refreshWorkspace()
        return id
    }

    fun deleteWorkSession(id: Long) {
        db.deleteWorkSession(id)
        refreshWorkspace()
    }

    fun getWorkSessionsForProject(projectId: Long): List<WorkSession> =
        db.getAllWorkSessions(projectId)

    /** Most recently active non-archived project, with its last session and session count. */
    fun continueProject(): ContinueProject? {
        val active = db.getAllProjects(includeArchived = false)
        if (active.isEmpty()) return null
        val byProject = db.getAllWorkSessions().groupBy { it.projectId }
        val chosen = active.maxWithOrNull(
            compareBy<Project> { p -> byProject[p.id]?.maxOfOrNull { it.startedAtMs } ?: Long.MIN_VALUE }
                .thenBy { it.updatedAt }
                .thenBy { it.id }
        ) ?: return null
        val sessions = byProject[chosen.id].orEmpty()
        return ContinueProject(chosen, sessions.firstOrNull(), sessions.size)
    }
}
