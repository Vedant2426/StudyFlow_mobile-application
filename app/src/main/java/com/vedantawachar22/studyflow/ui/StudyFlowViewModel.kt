package com.vedantawachar22.studyflow.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.vedantawachar22.studyflow.StudyFlowApp
import com.vedantawachar22.studyflow.alarm.AlarmScheduler
import com.vedantawachar22.studyflow.alarm.TimerStateManager
import com.vedantawachar22.studyflow.data.ActiveTimerState
import com.vedantawachar22.studyflow.data.ClassImportResult
import com.vedantawachar22.studyflow.data.ClassSession
import com.vedantawachar22.studyflow.data.ParsedClassRow
import com.vedantawachar22.studyflow.data.StudySession
import com.vedantawachar22.studyflow.data.TaskItem
import com.vedantawachar22.studyflow.data.ThemeMode
import com.vedantawachar22.studyflow.data.TimerSettings
import com.vedantawachar22.studyflow.importer.TimetableTableParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ImportPreviewUiState(
    val sourceName: String = "",
    val rows: List<ParsedClassRow> = emptyList(),
    val warnings: List<String> = emptyList(),
    val isLoading: Boolean = false
)

class StudyFlowViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as StudyFlowApp
    private val repo = app.repository

    val tasks: StateFlow<List<TaskItem>> = repo.tasks
    val classes: StateFlow<List<ClassSession>> = repo.classes
    val studySessions: StateFlow<List<StudySession>> = repo.studySessions
    val themeMode: StateFlow<ThemeMode> = repo.themeMode
    val leadMinutes: StateFlow<Int> = repo.leadMinutes

    private val _timer = MutableStateFlow(loadInitialTimer())
    val timer: StateFlow<ActiveTimerState> = _timer.asStateFlow()

    private val _importState = MutableStateFlow(ImportPreviewUiState())
    val importState: StateFlow<ImportPreviewUiState> = _importState.asStateFlow()

    private var timerJob: Job? = null

    init {
        if (_timer.value.isRunning && !_timer.value.isPaused) {
            startTicker()
        }
    }

    private fun loadInitialTimer(): ActiveTimerState {
        val (state, completion) = TimerStateManager.reconcile(app)
        if (completion != null) {
            TimerStateManager.showCompletionNotification(app, completion)
        }
        return state
    }

    private fun defaultTimer(): ActiveTimerState {
        val settings = repo.prefs.getTimerSettings()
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

    private fun persistTimerSettings() {
        val cur = _timer.value
        repo.prefs.saveTimerSettings(
            TimerSettings(
                isFocus = cur.isFocus,
                subject = cur.subject,
                focusMinutes = cur.focusMinutes,
                breakMinutes = cur.breakMinutes
            )
        )
    }

    // ---- Theme & Settings ----

    fun setThemeMode(mode: ThemeMode) = repo.setThemeMode(mode)

    fun setLeadMinutes(minutes: Int) = repo.setLeadMinutes(minutes)

    fun sendTestAlarm() {
        AlarmScheduler.showNotification(
            context = app,
            channelId = AlarmScheduler.CHANNEL_CLASSES,
            notificationId = 999_099,
            title = "StudyFlow Alarm Working",
            body = "Class reminders are active and will alert you ${leadMinutes.value} min before each class."
        )
    }

    // ---- Tasks ----

    fun addTask(task: TaskItem) = repo.addTask(task)
    fun updateTask(task: TaskItem) = repo.updateTask(task)
    fun toggleTaskCompletion(task: TaskItem) = repo.toggleTaskCompletion(task)
    fun deleteTask(id: Long) = repo.deleteTask(id)

    // ---- Classes ----

    fun addClass(cls: ClassSession) = repo.addClass(cls)
    fun updateClass(cls: ClassSession) = repo.updateClass(cls)
    fun deleteClass(cls: ClassSession) = repo.deleteClass(cls)
    fun toggleClassAlarm(cls: ClassSession) = repo.updateClass(cls.copy(alarmEnabled = !cls.alarmEnabled))
    fun clearAllClasses() = repo.clearAllClasses()

    // ---- Excel / CSV / Table Import ----

    fun parseTimetableUri(uri: Uri) {
        viewModelScope.launch {
            _importState.value = ImportPreviewUiState(isLoading = true)
            val result = withContext(Dispatchers.IO) {
                TimetableTableParser.parseFromUri(app, uri)
            }
            _importState.value = ImportPreviewUiState(
                sourceName = result.fileName,
                rows = result.rows,
                warnings = result.warnings,
                isLoading = false
            )
        }
    }

    fun parseRawTableText(text: String) {
        viewModelScope.launch {
            _importState.value = ImportPreviewUiState(isLoading = true)
            val result = withContext(Dispatchers.IO) {
                TimetableTableParser.parseFromRawTable(text)
            }
            _importState.value = ImportPreviewUiState(
                sourceName = result.fileName,
                rows = result.rows,
                warnings = result.warnings,
                isLoading = false
            )
        }
    }

    fun toggleImportRow(key: String) {
        val current = _importState.value
        _importState.value = current.copy(
            rows = current.rows.map { if (it.key == key) it.copy(selected = !it.selected) else it }
        )
    }

    fun selectAllImportRows(selected: Boolean) {
        val current = _importState.value
        _importState.value = current.copy(rows = current.rows.map { it.copy(selected = selected) })
    }

    fun clearImportPreview() {
        _importState.value = ImportPreviewUiState()
    }

    fun commitImport(selectedRows: List<ParsedClassRow>, replaceExisting: Boolean): ClassImportResult {
        val sessions = selectedRows.map { r ->
            ClassSession(
                subject = r.subject,
                days = listOf(r.dayOfWeek),
                startTime = r.startTime,
                endTime = r.endTime,
                room = r.room,
                batch = r.batch,
                alarmEnabled = true
            )
        }
        val result = repo.importClasses(sessions, replaceExisting)
        if (result.success) {
            _importState.value = ImportPreviewUiState()
        }
        return result
    }

    // ---- Study Timer ----

    fun updateTimerSubject(subject: String) {
        _timer.value = _timer.value.copy(subject = subject)
        persistTimerSettings()
        if (_timer.value.isRunning) repo.prefs.saveActiveTimer(_timer.value)
    }

    fun setTimerMode(isFocus: Boolean) {
        if (_timer.value.isRunning) return
        val mins = if (isFocus) _timer.value.focusMinutes else _timer.value.breakMinutes
        _timer.value = _timer.value.copy(
            isFocus = isFocus,
            totalSeconds = mins * 60,
            remainingSeconds = mins * 60
        )
        persistTimerSettings()
    }

    fun setFocusPreset(minutes: Int) {
        if (_timer.value.isRunning) return
        val total = if (_timer.value.isFocus) minutes * 60 else _timer.value.totalSeconds
        _timer.value = _timer.value.copy(
            focusMinutes = minutes,
            totalSeconds = total,
            remainingSeconds = if (_timer.value.isFocus) total else _timer.value.remainingSeconds
        )
        persistTimerSettings()
    }

    fun setBreakPreset(minutes: Int) {
        if (_timer.value.isRunning) return
        val total = if (!_timer.value.isFocus) minutes * 60 else _timer.value.totalSeconds
        _timer.value = _timer.value.copy(
            breakMinutes = minutes,
            totalSeconds = total,
            remainingSeconds = if (!_timer.value.isFocus) total else _timer.value.remainingSeconds
        )
        persistTimerSettings()
    }

    fun startOrResumeTimer() {
        val cur = _timer.value
        val now = System.currentTimeMillis()
        val remaining = if (cur.isRunning && !cur.isPaused) {
            TimerStateManager.remainingSeconds(cur, now)
        } else {
            cur.remainingSeconds
        }
        val startedAt = now - (cur.totalSeconds - remaining) * 1000L
        val endsAt = now + remaining * 1000L
        val next = cur.copy(
            isRunning = true,
            isPaused = false,
            remainingSeconds = remaining,
            startedAtMillis = startedAt,
            endsAtMillis = endsAt
        )
        _timer.value = next
        repo.prefs.saveActiveTimer(next)
        AlarmScheduler.scheduleTimerAlarm(app, endsAt, next.isFocus, next.subject)
        startTicker()
    }

    fun pauseTimer() {
        timerJob?.cancel()
        AlarmScheduler.cancelTimerAlarm(app)
        val cur = _timer.value
        val now = System.currentTimeMillis()
        val remaining = TimerStateManager.remainingSeconds(cur, now).coerceAtLeast(1)
        val next = cur.copy(
            isPaused = true,
            remainingSeconds = remaining,
            startedAtMillis = now - (cur.totalSeconds - remaining) * 1000L,
            endsAtMillis = now + remaining * 1000L
        )
        _timer.value = next
        repo.prefs.saveActiveTimer(next)
    }

    fun stopTimer() {
        timerJob?.cancel()
        AlarmScheduler.cancelTimerAlarm(app)
        val cur = _timer.value
        if (cur.isRunning && cur.isFocus) {
            val remaining = if (cur.isPaused) cur.remainingSeconds else TimerStateManager.remainingSeconds(cur)
            val mins = (cur.totalSeconds - remaining) / 60
            if (mins >= 1) {
                repo.addStudySession(
                    StudySession(
                        subject = cur.subject.ifBlank { "Focus Session" },
                        startTimeMillis = cur.startedAtMillis,
                        endTimeMillis = System.currentTimeMillis(),
                        durationMinutes = mins
                    )
                )
            }
        }
        repo.prefs.saveActiveTimer(null)
        _timer.value = defaultTimer()
    }

    fun deleteStudySession(id: Long) = repo.deleteStudySession(id)
    fun deleteStudySessions(ids: List<Long>) = repo.deleteStudySessions(ids)
    fun clearStudyHistory() = repo.clearStudyHistory()

    private fun startTicker() {
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            while (true) {
                val cur = _timer.value
                if (!cur.isRunning || cur.isPaused) break
                val left = TimerStateManager.remainingSeconds(cur)
                if (left <= 0) {
                    val completion = TimerStateManager.complete(app)
                    if (completion != null) {
                        TimerStateManager.showCompletionNotification(app, completion)
                    }
                    repo.refreshStudySessions()
                    _timer.value = defaultTimer()
                    break
                }
                if (left != cur.remainingSeconds) {
                    _timer.value = cur.copy(remainingSeconds = left)
                }
                delay(500L)
            }
        }
    }
}
