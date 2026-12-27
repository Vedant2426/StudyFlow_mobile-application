package com.vedantawachar22.studyflow.ui.screens

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vedantawachar22.studyflow.alarm.AlarmScheduler
import com.vedantawachar22.studyflow.data.ClassImportResult
import com.vedantawachar22.studyflow.data.StudyTime
import com.vedantawachar22.studyflow.ui.StudyFlowViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportTimetableScreen(
    vm: StudyFlowViewModel,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val state by vm.importState.collectAsStateWithLifecycle()
    val existingClasses by vm.classes.collectAsStateWithLifecycle()

    var pastedTable by remember { mutableStateOf("") }
    var replaceExisting by remember { mutableStateOf(false) }
    var selectedBatch by remember { mutableStateOf<String?>(null) }
    var showReplaceConfirm by remember { mutableStateOf(false) }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            vm.parseTimetableUri(uri)
        }
    }

    val availableBatches = remember(state.rows) {
        state.rows.map { it.batch.trim() }.filter { it.isNotEmpty() }.distinct().sorted()
    }

    val visibleRows = remember(state.rows, selectedBatch) {
        if (selectedBatch == null) state.rows
        else state.rows.filter { it.batch.isBlank() || it.batch.equals(selectedBatch, ignoreCase = true) }
    }

    val selectedCount = visibleRows.count { it.selected }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Import Excel / Table") },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 20.dp)
        ) {
            if (state.rows.isEmpty()) {
                LazyColumn(
                    contentPadding = PaddingValues(vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    item {
                        Card(
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Rounded.TableChart,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        "100% Offline Import",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                                Text(
                                    "Upload an .xlsx, .csv, or .tsv file — or paste your table below. " +
                                        "Supports both row format (Subject, Day, Start Time, End Time, Room, Batch) " +
                                        "and grid format (Days × Time slots).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }

                    item {
                        Button(
                            onClick = {
                                filePicker.launch(
                                    arrayOf(
                                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                        "text/csv",
                                        "text/tab-separated-values",
                                        "text/comma-separated-values",
                                        "application/octet-stream",
                                        "*/*"
                                    )
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp),
                            enabled = !state.isLoading
                        ) {
                            if (state.isLoading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            } else {
                                Icon(Icons.Rounded.UploadFile, null)
                                Spacer(Modifier.width(8.dp))
                                Text("Choose Excel (.xlsx) or CSV File")
                            }
                        }
                    }

                    if (state.warnings.isNotEmpty()) {
                        item {
                            Card(
                                shape = RoundedCornerShape(12.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                            ) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    state.warnings.forEach { w ->
                                        Text(
                                            w,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onErrorContainer
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Text("Or paste a table directly", style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(
                            value = pastedTable,
                            onValueChange = { pastedTable = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp),
                            placeholder = {
                                Text(
                                    "Subject, Day, Start Time, End Time, Room\n" +
                                        "Mathematics, Mon Wed Fri, 09:00, 10:00, R101\n" +
                                        "Physics, Tue Thu, 11:00, 12:00, Lab 2"
                                )
                            }
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = { vm.parseRawTableText(pastedTable) },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = pastedTable.isNotBlank() && !state.isLoading
                        ) {
                            Text("Preview Pasted Table")
                        }
                    }
                }
            } else {
                // Preview screen
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "${state.sourceName} · ${visibleRows.size} classes",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Row {
                        TextButton(onClick = { vm.selectAllImportRows(true) }) { Text("All") }
                        TextButton(onClick = { vm.selectAllImportRows(false) }) { Text("None") }
                    }
                }

                if (availableBatches.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = selectedBatch == null,
                            onClick = { selectedBatch = null },
                            label = { Text("All batches") }
                        )
                        availableBatches.forEach { b ->
                            FilterChip(
                                selected = selectedBatch == b,
                                onClick = { selectedBatch = b },
                                label = { Text("Batch $b") }
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Replace existing timetable", style = MaterialTheme.typography.bodyMedium)
                        if (replaceExisting) {
                            Text(
                                "Removes all saved classes across every batch, not just the filtered view.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Switch(checked = replaceExisting, onCheckedChange = { replaceExisting = it })
                }

                Spacer(Modifier.height(8.dp))

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 12.dp)
                ) {
                    items(visibleRows, key = { it.key }) { row ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { vm.toggleImportRow(row.key) },
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = row.selected,
                                    onCheckedChange = { vm.toggleImportRow(row.key) }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(row.subject, style = MaterialTheme.typography.titleSmall)
                                    val time = buildString {
                                        append(StudyTime.dayShortLabel(row.dayOfWeek))
                                        append(" · ")
                                        append(StudyTime.formatTimeDisplay(row.startTime))
                                        if (!row.endTime.isNullOrBlank()) {
                                            append("–${StudyTime.formatTimeDisplay(row.endTime)}")
                                        }
                                        if (row.room.isNotBlank()) append(" · ${row.room}")
                                        if (row.batch.isNotBlank()) append(" · Batch ${row.batch}")
                                    }
                                    Text(
                                        time,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { vm.clearImportPreview() },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Pick Another")
                    }
                    Button(
                        onClick = {
                            if (replaceExisting) {
                                showReplaceConfirm = true
                            } else {
                                val toImport = visibleRows.filter { it.selected }
                                val result = vm.commitImport(toImport, replaceExisting = false)
                                showImportResult(result, context)
                                if (result.success) onClose()
                            }
                        },
                        enabled = selectedCount > 0,
                        modifier = Modifier.weight(1.5f)
                    ) {
                        Text("Save $selectedCount Classes")
                    }
                }
            }
        }
    }

    if (showReplaceConfirm) {
        AlertDialog(
            onDismissRequest = { showReplaceConfirm = false },
            title = { Text("Replace existing timetable?") },
            text = {
                Text(
                    "This deletes all ${existingClasses.size} saved classes and saves " +
                        "${visibleRows.count { it.selected }} selected rows. " +
                        "Tasks, study history and settings are not affected."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showReplaceConfirm = false
                        val toImport = visibleRows.filter { it.selected }
                        val result = vm.commitImport(toImport, replaceExisting = true)
                        showImportResult(result, context)
                        if (result.success) onClose()
                    }
                ) {
                    Text("Replace")
                }
            },
            dismissButton = {
                TextButton(onClick = { showReplaceConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

private fun showImportResult(result: ClassImportResult, context: Context) {
    val message = if (!result.success) {
        val skipped = if (result.skippedCount > 0) {
            " (${result.skippedCount} invalid row${if (result.skippedCount == 1) "" else "s"} skipped)"
        } else ""
        "Could not save timetable$skipped. Existing classes were preserved."
    } else {
        buildString {
            append("Saved ${result.savedCount} class${if (result.savedCount == 1) "" else "es"}")
            if (result.replacedCount > 0) append(" and replaced ${result.replacedCount}")
            if (result.skippedCount > 0) {
                append(" (${result.skippedCount} invalid row${if (result.skippedCount == 1) "" else "s"} skipped)")
            }
            if (!AlarmScheduler.canScheduleExactAlarms(context)) {
                append(". Exact alarm permission is off; reminders may be delayed")
            }
            append('.')
        }
    }
    Toast.makeText(context, message, Toast.LENGTH_LONG).show()
}
