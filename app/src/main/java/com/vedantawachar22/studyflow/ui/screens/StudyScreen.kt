package com.vedantawachar22.studyflow.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vedantawachar22.studyflow.data.StudySession
import com.vedantawachar22.studyflow.data.StudyTime
import com.vedantawachar22.studyflow.ui.StudyFlowViewModel
import com.vedantawachar22.studyflow.ui.theme.EmeraldAccent
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun StudyScreen(vm: StudyFlowViewModel) {
    val timer by vm.timer.collectAsStateWithLifecycle()
    val sessions by vm.studySessions.collectAsStateWithLifecycle()

    // Snapshot the exact session IDs covered by the confirmation. A timer finishing
    // while the dialog is open must not widen the scope of "Delete N".
    var clearAllTargetIds by remember { mutableStateOf<List<Long>>(emptyList()) }
    var pendingSessionDelete by remember { mutableStateOf<StudySession?>(null) }

    val zone = ZoneId.systemDefault()
    val today = LocalDate.now()
    val weekStart = today.minusDays(6)

    val todayMinutes = sessions
        .filter { Instant.ofEpochMilli(it.startTimeMillis).atZone(zone).toLocalDate() == today }
        .sumOf { it.durationMinutes }
    val weekMinutes = sessions
        .filter { !Instant.ofEpochMilli(it.startTimeMillis).atZone(zone).toLocalDate().isBefore(weekStart) }
        .sumOf { it.durationMinutes }

    val progress = if (timer.totalSeconds > 0) {
        (timer.remainingSeconds.toFloat() / timer.totalSeconds.toFloat()).coerceIn(0f, 1f)
    } else 0f

    val mm = (timer.remainingSeconds / 60).toString().padStart(2, '0')
    val ss = (timer.remainingSeconds % 60).toString().padStart(2, '0')
    val ringColor = if (timer.isFocus) MaterialTheme.colorScheme.primary else EmeraldAccent
    val trackColor = MaterialTheme.colorScheme.surfaceVariant

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text("Study Timer", style = MaterialTheme.typography.headlineLarge)
        }

        // Focus / Break mode switch
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = timer.isFocus,
                    onClick = { vm.setTimerMode(true) },
                    enabled = !timer.isRunning,
                    label = { Text("Focus") }
                )
                FilterChip(
                    selected = !timer.isFocus,
                    onClick = { vm.setTimerMode(false) },
                    enabled = !timer.isRunning,
                    label = { Text("Break") }
                )
            }
        }

        // Circular timer ring
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(modifier = Modifier.size(240.dp), contentAlignment = Alignment.Center) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val stroke = 14.dp.toPx()
                        drawArc(
                            color = trackColor,
                            startAngle = 0f,
                            sweepAngle = 360f,
                            useCenter = false,
                            style = Stroke(width = stroke, cap = StrokeCap.Round)
                        )
                        drawArc(
                            color = ringColor,
                            startAngle = -90f,
                            sweepAngle = 360f * progress,
                            useCenter = false,
                            style = Stroke(width = stroke, cap = StrokeCap.Round)
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            "$mm:$ss",
                            fontSize = 48.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            if (timer.isFocus) "Focus" else "Break",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Subject input
        item {
            OutlinedTextField(
                value = timer.subject,
                onValueChange = { vm.updateTimerSubject(it) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("What are you studying?") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp)
            )
        }

        // Duration presets
        item {
            val presets = if (timer.isFocus) listOf(15, 25, 45, 60) else listOf(5, 10, 15)
            val activePreset = if (timer.isFocus) timer.focusMinutes else timer.breakMinutes
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                presets.forEach { min ->
                    FilterChip(
                        selected = activePreset == min,
                        onClick = {
                            if (timer.isFocus) vm.setFocusPreset(min) else vm.setBreakPreset(min)
                        },
                        enabled = !timer.isRunning,
                        label = { Text("${min}m") }
                    )
                }
            }
        }

        // Timer controls
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (!timer.isRunning || timer.isPaused) {
                    Button(
                        onClick = { vm.startOrResumeTimer() },
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, null)
                        Spacer(Modifier.width(6.dp))
                        Text(if (timer.isPaused) "Resume" else "Start")
                    }
                } else {
                    Button(
                        onClick = { vm.pauseTimer() },
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                    ) {
                        Icon(Icons.Rounded.Pause, null)
                        Spacer(Modifier.width(6.dp))
                        Text("Pause")
                    }
                }
                if (timer.isRunning) {
                    OutlinedButton(
                        onClick = { vm.stopTimer() },
                        modifier = Modifier.height(52.dp)
                    ) {
                        Icon(Icons.Rounded.Stop, null)
                        Spacer(Modifier.width(4.dp))
                        Text("Stop")
                    }
                }
            }
        }

        // Quick stats
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Card(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(StudyTime.formatDuration(todayMinutes), style = MaterialTheme.typography.headlineMedium)
                        Text("Today", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Card(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(StudyTime.formatDuration(weekMinutes), style = MaterialTheme.typography.headlineMedium)
                        Text("Last 7 days", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        // History header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Recent Sessions", style = MaterialTheme.typography.titleMedium)
                if (sessions.isNotEmpty()) {
                    TextButton(onClick = { clearAllTargetIds = sessions.map { it.id } }) {
                        Text("Clear all")
                    }
                }
            }
        }

        if (sessions.isEmpty()) {
            item {
                Text(
                    "Completed focus sessions will appear here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            val fmt = DateTimeFormatter.ofPattern("MMM d · h:mm a", Locale.getDefault())
            items(sessions.take(15), key = { it.id }) { session ->
                val dateLabel = Instant.ofEpochMilli(session.startTimeMillis).atZone(zone).format(fmt)
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(session.subject, style = MaterialTheme.typography.titleSmall)
                            Text(
                                "$dateLabel · ${StudyTime.formatDuration(session.durationMinutes)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { pendingSessionDelete = session }) {
                            Icon(
                                Icons.Rounded.Delete,
                                contentDescription = "Delete session",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    val clearAllIds = clearAllTargetIds
    if (clearAllIds.isNotEmpty()) {
        DeleteConfirmationDialog(
            title = "Clear all study history?",
            message = "This permanently deletes all ${clearAllIds.size} study session${if (clearAllIds.size == 1) "" else "s"} shown when you opened this dialog. This cannot be undone.",
            confirmLabel = "Delete ${clearAllIds.size}",
            onConfirm = {
                clearAllTargetIds = emptyList()
                vm.deleteStudySessions(clearAllIds)
            },
            onDismiss = { clearAllTargetIds = emptyList() }
        )
    }

    val pendingSession = pendingSessionDelete
    if (pendingSession != null) {
        DeleteConfirmationDialog(
            title = "Delete study session?",
            message = "This permanently deletes \"${pendingSession.subject}\" (${StudyTime.formatDuration(pendingSession.durationMinutes)}). This cannot be undone.",
            onConfirm = {
                pendingSessionDelete = null
                vm.deleteStudySession(pendingSession.id)
            },
            onDismiss = { pendingSessionDelete = null }
        )
    }
}
