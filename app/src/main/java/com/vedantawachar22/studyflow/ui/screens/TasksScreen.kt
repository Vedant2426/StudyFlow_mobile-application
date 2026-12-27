package com.vedantawachar22.studyflow.ui.screens

import android.app.DatePickerDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vedantawachar22.studyflow.data.StudyTime
import com.vedantawachar22.studyflow.data.TaskItem
import com.vedantawachar22.studyflow.data.TaskPriority
import com.vedantawachar22.studyflow.ui.StudyFlowViewModel
import com.vedantawachar22.studyflow.ui.theme.AmberAccent
import com.vedantawachar22.studyflow.ui.theme.EmeraldAccent
import java.time.LocalDate

private enum class TaskFilter(val label: String) { ALL("All"), PENDING("Pending"), COMPLETED("Done") }
private enum class TaskSort(val label: String) { DUE("Due date"), PRIORITY("Priority"), RECENT("Recent") }

@Composable
fun TasksScreen(vm: StudyFlowViewModel) {
    val tasks by vm.tasks.collectAsStateWithLifecycle()

    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(TaskFilter.ALL) }
    var sort by remember { mutableStateOf(TaskSort.DUE) }
    var showDialog by remember { mutableStateOf(false) }
    var editingTask by remember { mutableStateOf<TaskItem?>(null) }
    var pendingDelete by remember { mutableStateOf<TaskItem?>(null) }

    val filtered = remember(tasks, query, filter, sort) {
        val q = query.trim().lowercase()
        tasks
            .filter { task ->
                val matchesSearch = q.isEmpty() ||
                    task.title.lowercase().contains(q) ||
                    task.subject.lowercase().contains(q) ||
                    task.details.lowercase().contains(q)
                val matchesFilter = when (filter) {
                    TaskFilter.ALL -> true
                    TaskFilter.PENDING -> !task.completed
                    TaskFilter.COMPLETED -> task.completed
                }
                matchesSearch && matchesFilter
            }
            .sortedWith(
                compareBy<TaskItem> {
                    val overdue = !it.completed && (StudyTime.daysFromToday(it.dueDate) ?: 0L) < 0L
                    if (overdue) 0 else 1
                }.thenBy { if (it.completed) 1 else 0 }
                    .thenComparator { a, b ->
                        when (sort) {
                            TaskSort.DUE -> a.dueDate.compareTo(b.dueDate)
                                .takeIf { it != 0 } ?: a.priority.rank.compareTo(b.priority.rank)
                            TaskSort.PRIORITY -> a.priority.rank.compareTo(b.priority.rank)
                                .takeIf { it != 0 } ?: a.dueDate.compareTo(b.dueDate)
                            TaskSort.RECENT -> b.createdAt.compareTo(a.createdAt)
                        }
                    }
            )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp)
        ) {
            Spacer(Modifier.height(16.dp))
            Text("Tasks", style = MaterialTheme.typography.headlineLarge)
            Spacer(Modifier.height(12.dp))

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Search tasks or subjects...") },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp)
            )
            Spacer(Modifier.height(10.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TaskFilter.entries.forEach { f ->
                    FilterChip(
                        selected = filter == f,
                        onClick = { filter = f },
                        label = { Text(f.label) }
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TaskSort.entries.forEach { s ->
                    FilterChip(
                        selected = sort == s,
                        onClick = { sort = s },
                        label = { Text(s.label) }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))

            if (filtered.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        if (tasks.isEmpty()) "No tasks yet. Tap + to add your first assignment or exam."
                        else "No matching tasks.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(top = 4.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(filtered, key = { it.id }) { task ->
                        TaskRowCard(
                            task = task,
                            onToggle = { vm.toggleTaskCompletion(task) },
                            onEdit = {
                                editingTask = task
                                showDialog = true
                            },
                            onDelete = { pendingDelete = task }
                        )
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = {
                editingTask = null
                showDialog = true
            },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(20.dp)
        ) {
            Icon(Icons.Rounded.Add, contentDescription = "Add task")
        }
    }

    if (showDialog) {
        TaskEditorDialog(
            initial = editingTask,
            onDismiss = { showDialog = false },
            onSave = { saved ->
                if (saved.id == 0L) vm.addTask(saved) else vm.updateTask(saved)
                showDialog = false
            }
        )
    }

    val taskToDelete = pendingDelete
    if (taskToDelete != null) {
        DeleteConfirmationDialog(
            title = "Delete task?",
            message = "This permanently deletes \"${taskToDelete.title}\". This cannot be undone.",
            onConfirm = {
                pendingDelete = null
                vm.deleteTask(taskToDelete.id)
            },
            onDismiss = { pendingDelete = null }
        )
    }
}

@Composable
private fun TaskRowCard(
    task: TaskItem,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val days = StudyTime.daysFromToday(task.dueDate)
    val isOverdue = !task.completed && (days ?: 0L) < 0L
    val priorityColor = when (task.priority) {
        TaskPriority.HIGH -> MaterialTheme.colorScheme.error
        TaskPriority.MEDIUM -> AmberAccent
        TaskPriority.LOW -> EmeraldAccent
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onEdit),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = 1.dp,
            color = if (isOverdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(checked = task.completed, onCheckedChange = { onToggle() })
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = task.title,
                    style = MaterialTheme.typography.titleSmall,
                    textDecoration = if (task.completed) TextDecoration.LineThrough else TextDecoration.None,
                    color = if (task.completed) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        task.subject,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = priorityColor.copy(alpha = 0.16f)
                    ) {
                        Text(
                            task.priority.label,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = priorityColor
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (isOverdue) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            StudyTime.relativeDateLabel(task.dueDate),
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isOverdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (task.details.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        task.details,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Rounded.Delete,
                    contentDescription = "Delete task",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun TaskEditorDialog(
    initial: TaskItem?,
    onDismiss: () -> Unit,
    onSave: (TaskItem) -> Unit
) {
    val context = LocalContext.current
    var title by remember { mutableStateOf(initial?.title.orEmpty()) }
    var subject by remember { mutableStateOf(initial?.subject.orEmpty()) }
    var details by remember { mutableStateOf(initial?.details.orEmpty()) }
    var dueDate by remember { mutableStateOf(initial?.dueDate ?: StudyTime.todayKey()) }
    var priority by remember { mutableStateOf(initial?.priority ?: TaskPriority.MEDIUM) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "New Task" else "Edit Task") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = subject,
                    onValueChange = { subject = it },
                    label = { Text("Subject *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = details,
                    onValueChange = { details = it },
                    label = { Text("Notes (optional)") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(
                    onClick = {
                        val current = StudyTime.parseDate(dueDate) ?: LocalDate.now()
                        DatePickerDialog(
                            context,
                            { _, y, m, d ->
                                dueDate = LocalDate.of(y, m + 1, d).toString()
                            },
                            current.year,
                            current.monthValue - 1,
                            current.dayOfMonth
                        ).show()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.CalendarToday, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Due: ${StudyTime.formatDateDisplay(dueDate)}")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TaskPriority.entries.forEach { p ->
                        FilterChip(
                            selected = priority == p,
                            onClick = { priority = p },
                            label = { Text(p.label) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        TaskItem(
                            id = initial?.id ?: 0L,
                            title = title.trim(),
                            subject = subject.trim().ifBlank { "General" },
                            details = details.trim(),
                            dueDate = dueDate,
                            completed = initial?.completed ?: false,
                            priority = priority,
                            createdAt = initial?.createdAt ?: System.currentTimeMillis()
                        )
                    )
                },
                enabled = title.isNotBlank()
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
