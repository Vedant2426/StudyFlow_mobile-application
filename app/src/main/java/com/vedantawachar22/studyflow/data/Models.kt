package com.vedantawachar22.studyflow.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

enum class ThemeMode {
    LIGHT, DARK, SYSTEM
}

enum class TaskPriority(val label: String, val rank: Int) {
    HIGH("High", 0),
    MEDIUM("Medium", 1),
    LOW("Low", 2);

    companion object {
        fun fromString(value: String?): TaskPriority =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: MEDIUM
    }
}

data class TaskItem(
    val id: Long = 0,
    val title: String,
    val subject: String,
    val details: String = "",
    val dueDate: String, // YYYY-MM-DD (local)
    val completed: Boolean = false,
    val priority: TaskPriority = TaskPriority.MEDIUM,
    val createdAt: Long = System.currentTimeMillis()
)

data class ClassSession(
    val id: Long = 0,
    val subject: String,
    val days: List<Int>, // 1=Mon .. 7=Sun (java.time.DayOfWeek.value)
    val startTime: String, // HH:mm 24h
    val endTime: String? = null, // HH:mm 24h
    val room: String = "",
    val batch: String = "",
    val alarmEnabled: Boolean = true
) {
    fun isValid(): Boolean {
        if (subject.isBlank()) return false
        if (days.isEmpty() || days.any { it !in 1..7 }) return false
        val start = StudyTime.toMinutesOfDay(startTime) ?: return false
        val end = endTime?.takeIf { it.isNotBlank() }?.let { StudyTime.toMinutesOfDay(it) ?: return false }
        return end == null || end > start
    }
}

data class StudySession(
    val id: Long = 0,
    val subject: String,
    val startTimeMillis: Long,
    val endTimeMillis: Long,
    val durationMinutes: Int
)

/** Public portfolio fields only — never includes private notes, blockers, or work history. */
data class PortfolioProjectFields(
    val name: String,
    val summary: String,
    val stack: String,
    val contribution: String,
    val githubUrl: String,
    val liveUrl: String
)

data class Project(
    val id: Long = 0,
    val name: String,
    val summary: String = "",
    val stack: String = "",
    val contribution: String = "",
    val githubUrl: String = "",
    val liveUrl: String = "",
    val privateNotes: String = "",
    val blocker: String = "",
    val blockerAudioPath: String = "",
    val nextAction: String = "",
    val isPrivateDraft: Boolean = true,
    val isArchived: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun portfolioFields(): PortfolioProjectFields = PortfolioProjectFields(
        name = name,
        summary = summary,
        stack = stack,
        contribution = contribution,
        githubUrl = githubUrl,
        liveUrl = liveUrl
    )
}

data class Achievement(
    val id: Long = 0,
    val projectId: Long,
    val title: String,
    val details: String = "",
    val achievedAt: Long = System.currentTimeMillis(),
    val isPrivateDraft: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun portfolioFields(): PortfolioAchievementFields = PortfolioAchievementFields(
        title = title,
        details = details,
        achievedAt = achievedAt
    )
}

data class PortfolioAchievementFields(
    val title: String,
    val details: String,
    val achievedAt: Long
)

data class WorkSession(
    val id: Long = 0,
    val projectId: Long,
    val startedAtMs: Long,
    val endedAtMs: Long,
    val durationMinutes: Int,
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

data class ContinueProject(
    val project: Project,
    val lastSession: WorkSession?,
    val sessionCount: Int
)

data class ActiveTimerState(
    val isFocus: Boolean,
    val isRunning: Boolean,
    val isPaused: Boolean,
    val subject: String,
    val focusMinutes: Int,
    val breakMinutes: Int,
    val totalSeconds: Int,
    val remainingSeconds: Int,
    val endsAtMillis: Long,
    val startedAtMillis: Long
)

data class ParsedClassRow(
    val key: String,
    val dayOfWeek: Int, // 1=Mon .. 7=Sun
    val startTime: String, // HH:mm
    val endTime: String?, // HH:mm
    val subject: String,
    val room: String,
    val batch: String,
    val selected: Boolean = true
)

object StudyTime {
    private val displayTimeFormatter = DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault())
    private val displayDateFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.getDefault())
    private val storageDateFormatter = DateTimeFormatter.ISO_LOCAL_DATE

    fun todayKey(): String = LocalDate.now().format(storageDateFormatter)

    fun parseDate(dateKey: String): LocalDate? =
        runCatching { LocalDate.parse(dateKey.trim(), storageDateFormatter) }.getOrNull()

    fun formatDateDisplay(dateKey: String): String =
        parseDate(dateKey)?.format(displayDateFormatter) ?: dateKey

    fun daysFromToday(dateKey: String): Long? {
        val date = parseDate(dateKey) ?: return null
        return ChronoUnit.DAYS.between(LocalDate.now(), date)
    }

    fun relativeDateLabel(dateKey: String): String {
        val diff = daysFromToday(dateKey) ?: return dateKey
        return when {
            diff == 0L -> "Today"
            diff == 1L -> "Tomorrow"
            diff == -1L -> "Yesterday"
            diff < -1L -> "Overdue ${-diff}d"
            else -> "In ${diff}d"
        }
    }

    fun parseTime(time24: String): LocalTime? {
        val parts = time24.trim().split(":")
        if (parts.size != 2) return null
        val h = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        if (h !in 0..23 || m !in 0..59) return null
        return LocalTime.of(h, m)
    }

    fun formatTime24(hour: Int, minute: Int): String =
        "%02d:%02d".format(Locale.ROOT, hour.coerceIn(0, 23), minute.coerceIn(0, 59))

    fun formatTimeDisplay(time24: String): String =
        parseTime(time24)?.format(displayTimeFormatter) ?: time24

    fun toMinutesOfDay(time24: String): Int? =
        parseTime(time24)?.let { it.hour * 60 + it.minute }

    fun dayShortLabel(dayOfWeek: Int): String =
        DayOfWeek.of(dayOfWeek.coerceIn(1, 7)).getDisplayName(TextStyle.SHORT, Locale.getDefault())

    fun formatDuration(totalMinutes: Int): String {
        val hours = totalMinutes / 60
        val mins = totalMinutes % 60
        return if (hours > 0) "${hours}h ${mins}m" else "${mins}m"
    }

    fun findConflict(
        existing: List<ClassSession>,
        days: List<Int>,
        startTime: String,
        endTime: String?,
        ignoreId: Long? = null
    ): ClassSession? {
        val candStart = toMinutesOfDay(startTime) ?: return null
        val candEnd = endTime?.let { toMinutesOfDay(it) }?.takeIf { it > candStart } ?: (candStart + 60)
        return existing.firstOrNull { cls ->
            if (ignoreId != null && cls.id == ignoreId) return@firstOrNull false
            if (cls.days.none { it in days }) return@firstOrNull false
            val s = toMinutesOfDay(cls.startTime) ?: return@firstOrNull false
            val e = cls.endTime?.let { toMinutesOfDay(it) }?.takeIf { it > s } ?: (s + 60)
            candStart < e && s < candEnd
        }
    }
}
