package com.vedantawachar22.studyflow.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.vedantawachar22.studyflow.StudyFlowApp
import com.vedantawachar22.studyflow.alarm.AlarmScheduler
import com.vedantawachar22.studyflow.data.ActiveTimerState
import com.vedantawachar22.studyflow.data.ClassImportResult
import com.vedantawachar22.studyflow.data.ClassSession
import com.vedantawachar22.studyflow.data.ParsedClassRow
import com.vedantawachar22.studyflow.data.StudySession
import com.vedantawachar22.studyflow.data.TaskItem
import com.vedantawachar22.studyflow.data.ThemeMode
import com.vedantawachar22.studyflow.importer.TimetableTableParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt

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
        val saved = repo.prefs.getActiveTimer()
        if (saved != null && saved.isRunning && !saved.isPaused) {
            val left = ((saved.endsAtMillis - System.currentTimeMillis()) / 1000L).toInt()
            if (left <= 0) {
                // Finished while closed
                if (saved.isFocus) {
                    val mins = max(1, (saved.totalSeconds / 60f).roundToInt())
                    repo.addStudySession(
                        StudySession(
                            subject = saved.subject.ifBlank { "Focus Session" },
                            startTimeMillis = saved.startedAtMillis,
                            endTimeMillis = saved.endsAtMillis,
                            durationMinutes = mins
                        )
                    )
                }
                repo.prefs.saveActiveTimer(null)
                return defaultTimer(saved.focusMinutes, saved.breakMinutes)
            }
            return saved.copy(remainingSeconds = left)
        }
        return saved ?: defaultTimer(25, 5)
    }

    private fun defaultTimer(focusMin: Int, breakMin: Int): ActiveTimerState = ActiveTimerState(
        isFocus = true,
        isRunning = false,
        isPaused = false,
        subject = "",
        focusMinutes = focusMin,
        breakMinutes = breakMin,
        totalSeconds = focusMin * 60,
        remainingSeconds = focusMin * 60,
        endsAtMillis = 0L,
        startedAtMillis = 0L
    )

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
    }

    fun setFocusPreset(minutes: Int) {
        if (_timer.value.isRunning) return
        val total = if (_timer.value.isFocus) minutes * 60 else _timer.value.totalSeconds
        _timer.value = _timer.value.copy(
            focusMinutes = minutes,
            totalSeconds = total,
            remainingSeconds = if (_timer.value.isFocus) total else _timer.value.remainingSeconds
        )
    }

    fun setBreakPreset(minutes: Int) {
        if (_timer.value.isRunning) return
        val total = if (!_timer.value.isFocus) minutes * 60 else _timer.value.totalSeconds
        _timer.value = _timer.value.copy(
            breakMinutes = minutes,
            totalSeconds = total,
            remainingSeconds = if (!_timer.value.isFocus) total else _timer.value.remainingSeconds
        )
    }

    fun startOrResumeTimer() {
        val cur = _timer.value
        val now = System.currentTimeMillis()
        val endsAt = now + cur.remainingSeconds * 1000L
        val next = cur.copy(
            isRunning = true,
            isPaused = false,
            endsAtMillis = endsAt,
            startedAtMillis = if (cur.isRunning) cur.startedAtMillis else now
        )
        _timer.value = next
        repo.prefs.saveActiveTimer(next)
        AlarmScheduler.scheduleTimerAlarm(app, endsAt, next.isFocus, next.subject)
        startTicker()
    }

    fun pauseTimer() {
        timerJob?.cancel()
        AlarmScheduler.cancelTimerAlarm(app)
        val next = _timer.value.copy(isPaused = true)
        _timer.value = next
        repo.prefs.saveActiveTimer(next)
    }

    fun stopTimer() {
        timerJob?.cancel()
        AlarmScheduler.cancelTimerAlarm(app)
        val cur = _timer.value
        if (cur.isRunning && cur.isFocus) {
            val elapsedSec = cur.totalSeconds - cur.remainingSeconds
            val mins = elapsedSec / 60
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
        _timer.value = defaultTimer(cur.focusMinutes, cur.breakMinutes)
    }

    fun deleteStudySession(id: Long) = repo.deleteStudySession(id)
    fun clearStudyHistory() = repo.clearStudyHistory()

    private fun startTicker() {
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            while (true) {
                val cur = _timer.value
                if (!cur.isRunning || cur.isPaused) break
                val left = ((cur.endsAtMillis - System.currentTimeMillis()) / 1000L).toInt().coerceAtLeast(0)
                _timer.value = cur.copy(remainingSeconds = left)
                if (left <= 0) {
                    AlarmScheduler.cancelTimerAlarm(app)
                    if (cur.isFocus) {
                        val mins = max(1, (cur.totalSeconds / 60f).roundToInt())
                        repo.addStudySession(
                            StudySession(
                                subject = cur.subject.ifBlank { "Focus Session" },
                                startTimeMillis = cur.startedAtMillis,
                                endTimeMillis = System.currentTimeMillis(),
                                durationMinutes = mins
                            )
                        )
                    }
                    AlarmScheduler.showNotification(
                        context = app,
                        channelId = AlarmScheduler.CHANNEL_TIMER,
                        notificationId = 999_002,
                        title = if (cur.isFocus) "Focus session complete" else "Break is over",
                        body = if (cur.isFocus) "Logged \"${cur.subject.ifBlank { "Focus Session" }}\"." else "Ready for your next block?"
                    )
                    repo.prefs.saveActiveTimer(null)
                    _timer.value = defaultTimer(cur.focusMinutes, cur.breakMinutes)
                    break
                }
                delay(500L)
            }
        }
    }
}
