package com.vedantawachar22.studyflow.ui.screens

import android.app.TimePickerDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vedantawachar22.studyflow.data.ClassSession
import com.vedantawachar22.studyflow.data.StudyTime
import com.vedantawachar22.studyflow.ui.StudyFlowViewModel
import com.vedantawachar22.studyflow.ui.theme.EmeraldAccent
import java.time.LocalDate
import java.time.LocalTime

@Composable
fun TimetableScreen(
    vm: StudyFlowViewModel,
    onOpenImporter: () -> Unit
) {
    val classes by vm.classes.collectAsStateWithLifecycle()
    val leadMinutes by vm.leadMinutes.collectAsStateWithLifecycle()

    val todayDow = LocalDate.now().dayOfWeek.value
    var activeDay by remember { mutableIntStateOf(todayDow) }
    var showDialog by remember { mutableStateOf(false) }
    var editingClass by remember { mutableStateOf<ClassSession?>(null) }
    var pendingDelete by remember { mutableStateOf<ClassSession?>(null) }

    val dayClasses = remember(classes, activeDay) {
        classes
            .filter { activeDay in it.days }
            .sortedBy { it.startTime }
    }

    val nowMinutes = LocalTime.now().let { it.hour * 60 + it.minute }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp)
        ) {
            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Timetable", style = MaterialTheme.typography.headlineLarge)
                    Text(
                        "Alarms ring ${if (leadMinutes == 0) "at start" else "$leadMinutes min before"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(onClick = onOpenImporter) {
                    Icon(Icons.Rounded.UploadFile, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Import")
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                (1..7).forEach { day ->
                    val count = classes.count { day in it.days }
                    FilterChip(
                        selected = activeDay == day,
                        onClick = { activeDay = day },
                        label = {
                            val label = StudyTime.dayShortLabel(day)
                            Text(if (count > 0) "$label ($count)" else label)
                        }
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            if (dayClasses.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            "No classes on ${StudyTime.dayShortLabel(activeDay)}",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(onClick = onOpenImporter) {
                            Icon(Icons.Rounded.UploadFile, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Upload Excel / CSV Sheet")
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(top = 4.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(dayClasses, key = { it.id }) { cls ->
                        val statusTag = if (activeDay == todayDow) {
                            val s = StudyTime.toMinutesOfDay(cls.startTime) ?: 0
                            val e = cls.endTime?.let { StudyTime.toMinutesOfDay(it) } ?: (s + 60)
                            when {
                                nowMinutes in s until e -> "NOW"
                                nowMinutes < s -> "NEXT"
                                else -> "DONE"
                            }
                        } else null

                        ClassSessionCard(
                            cls = cls,
                            statusTag = statusTag,
                            onEdit = {
                                editingClass = cls
                                showDialog = true
                            },
                            onToggleAlarm = { vm.toggleClassAlarm(cls) },
                            onDelete = { pendingDelete = cls }
                        )
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = {
                editingClass = null
                showDialog = true
            },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(20.dp)
        ) {
            Icon(Icons.Rounded.Add, contentDescription = "Add class")
        }
    }

    if (showDialog) {
        ClassEditorDialog(
            initial = editingClass,
            defaultDay = activeDay,
            existingClasses = classes,
            onDismiss = { showDialog = false },
            onSave = { saved ->
                if (saved.id == 0L) vm.addClass(saved) else vm.updateClass(saved)
                showDialog = false
            }
        )
    }

    val classToDelete = pendingDelete
    if (classToDelete != null) {
        val dayLabel = classToDelete.days.firstOrNull()?.let { StudyTime.dayShortLabel(it) }.orEmpty()
        DeleteConfirmationDialog(
            title = "Delete class?",
            message = "This permanently deletes \"${classToDelete.subject}\" ($dayLabel ${StudyTime.formatTimeDisplay(classToDelete.startTime)}) and its alarms. This cannot be undone.",
            onConfirm = {
                pendingDelete = null
                vm.deleteClass(classToDelete)
            },
            onDismiss = { pendingDelete = null }
        )
    }
}

@Composable
private fun ClassSessionCard(
    cls: ClassSession,
    statusTag: String?,
    onEdit: () -> Unit,
    onToggleAlarm: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onEdit),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = 1.dp,
            color = if (statusTag == "NOW") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        cls.subject,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    if (statusTag != null) {
                        val color = when (statusTag) {
                            "NOW" -> EmeraldAccent
                            "NEXT" -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = color.copy(alpha = 0.16f)
                        ) {
                            Text(
                                statusTag,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = color
                            )
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                val range = buildString {
                    append(StudyTime.formatTimeDisplay(cls.startTime))
                    if (!cls.endTime.isNullOrBlank()) {
                        append(" – ${StudyTime.formatTimeDisplay(cls.endTime)}")
                    }
                }
                Text(
                    range,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                val meta = listOfNotNull(
                    cls.room.takeIf { it.isNotBlank() },
                    cls.batch.takeIf { it.isNotBlank() }?.let { "Batch $it" }
                ).joinToString(" · ")
                if (meta.isNotBlank()) {
                    Text(
                        meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.Alarm,
                        contentDescription = null,
                        tint = if (cls.alarmEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Switch(checked = cls.alarmEnabled, onCheckedChange = { onToggleAlarm() })
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                    Icon(
                        Icons.Rounded.Delete,
                        contentDescription = "Delete class",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ClassEditorDialog(
    initial: ClassSession?,
    defaultDay: Int,
    existingClasses: List<ClassSession>,
    onDismiss: () -> Unit,
    onSave: (ClassSession) -> Unit
) {
    val context = LocalContext.current
    var subject by remember { mutableStateOf(initial?.subject.orEmpty()) }
    var room by remember { mutableStateOf(initial?.room.orEmpty()) }
    var batch by remember { mutableStateOf(initial?.batch.orEmpty()) }
    var startTime by remember { mutableStateOf(initial?.startTime ?: "09:00") }
    var endTime by remember { mutableStateOf(initial?.endTime ?: "10:00") }
    var selectedDays by remember { mutableStateOf(initial?.days?.toSet() ?: setOf(defaultDay)) }
    var alarmEnabled by remember { mutableStateOf(initial?.alarmEnabled ?: true) }

    val conflict = remember(selectedDays, startTime, endTime, existingClasses) {
        if (selectedDays.isEmpty()) null
        else StudyTime.findConflict(existingClasses, selectedDays.toList(), startTime, endTime, initial?.id)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add Class" else "Edit Class") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = subject,
                    onValueChange = { subject = it },
                    label = { Text("Subject *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = room,
                    onValueChange = { room = it },
                    label = { Text("Room / Lab") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = batch,
                    onValueChange = { batch = it },
                    label = { Text("Batch (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        onClick = {
                            val t = StudyTime.parseTime(startTime) ?: LocalTime.of(9, 0)
                            TimePickerDialog(
                                context,
                                { _, h, m -> startTime = StudyTime.formatTime24(h, m) },
                                t.hour, t.minute, false
                            ).show()
                        }
                    ) {
                        Icon(Icons.Rounded.Schedule, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(StudyTime.formatTimeDisplay(startTime))
                    }
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        onClick = {
                            val t = StudyTime.parseTime(endTime) ?: LocalTime.of(10, 0)
                            TimePickerDialog(
                                context,
                                { _, h, m -> endTime = StudyTime.formatTime24(h, m) },
                                t.hour, t.minute, false
                            ).show()
                        }
                    ) {
                        Text(StudyTime.formatTimeDisplay(endTime))
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    (1..7).forEach { day ->
                        FilterChip(
                            selected = day in selectedDays,
                            onClick = {
                                selectedDays = if (day in selectedDays) selectedDays - day else selectedDays + day
                            },
                            label = { Text(StudyTime.dayShortLabel(day)) }
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Enable alarm reminder", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = alarmEnabled, onCheckedChange = { alarmEnabled = it })
                }
                if (conflict != null) {
                    Text(
                        "Overlaps with \"${conflict.subject}\" (${StudyTime.formatTimeDisplay(conflict.startTime)}).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        ClassSession(
                            id = initial?.id ?: 0L,
                            subject = subject.trim(),
                            days = selectedDays.sorted(),
                            startTime = startTime,
                            endTime = endTime.ifBlank { null },
                            room = room.trim(),
                            batch = batch.trim(),
                            alarmEnabled = alarmEnabled
                        )
                    )
                },
                enabled = subject.isNotBlank() && selectedDays.isNotEmpty()
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
