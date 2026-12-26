package com.vedantawachar22.studyflow

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vedantawachar22.studyflow.data.StudyTime
import com.vedantawachar22.studyflow.ui.StudyFlowViewModel
import com.vedantawachar22.studyflow.ui.screens.DashboardScreen
import com.vedantawachar22.studyflow.ui.screens.ImportTimetableScreen
import com.vedantawachar22.studyflow.ui.screens.StudyScreen
import com.vedantawachar22.studyflow.ui.screens.TasksScreen
import com.vedantawachar22.studyflow.ui.screens.TimetableScreen
import com.vedantawachar22.studyflow.ui.theme.StudyFlowTheme
import java.time.LocalDate

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: StudyFlowViewModel = viewModel()
            val themeMode by vm.themeMode.collectAsStateWithLifecycle()
            StudyFlowTheme(themeMode = themeMode) {
                StudyFlowRoot(vm)
            }
        }
    }
}

private enum class NavTab(val label: String, val icon: ImageVector) {
    DASHBOARD("Dashboard", Icons.Rounded.Dashboard),
    TASKS("Tasks", Icons.Rounded.CheckCircle),
    TIMETABLE("Timetable", Icons.Rounded.CalendarMonth),
    STUDY("Study", Icons.Rounded.Timer)
}

@Composable
private fun StudyFlowRoot(vm: StudyFlowViewModel) {
    val context = LocalContext.current
    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = {}
    )

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    var selectedTabIndex by rememberSaveable { mutableIntStateOf(0) }
    var showImporter by rememberSaveable { mutableStateOf(false) }

    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val classes by vm.classes.collectAsStateWithLifecycle()

    val urgentTasksCount = tasks.count { task ->
        if (task.completed) return@count false
        val diff = StudyTime.daysFromToday(task.dueDate)
        diff == null || diff <= 1L
    }
    val todayDow = LocalDate.now().dayOfWeek.value
    val todayClassCount = classes.count { todayDow in it.days }

    if (showImporter) {
        ImportTimetableScreen(
            vm = vm,
            onClose = {
                vm.clearImportPreview()
                showImporter = false
            }
        )
        return
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                NavTab.entries.forEachIndexed { index, tab ->
                    val badgeCount = when (tab) {
                        NavTab.TASKS -> urgentTasksCount
                        NavTab.TIMETABLE -> todayClassCount
                        else -> 0
                    }
                    NavigationBarItem(
                        selected = selectedTabIndex == index,
                        onClick = { selectedTabIndex = index },
                        icon = {
                            if (badgeCount > 0) {
                                BadgedBox(
                                    badge = {
                                        Badge(
                                            containerColor = if (tab == NavTab.TASKS)
                                                MaterialTheme.colorScheme.error
                                            else
                                                MaterialTheme.colorScheme.primary
                                        ) {
                                            Text(badgeCount.toString())
                                        }
                                    }
                                ) {
                                    Icon(tab.icon, contentDescription = tab.label)
                                }
                            } else {
                                Icon(tab.icon, contentDescription = tab.label)
                            }
                        },
                        label = { Text(tab.label) }
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (NavTab.entries[selectedTabIndex]) {
                NavTab.DASHBOARD -> DashboardScreen(
                    vm = vm,
                    onGoToTasks = { selectedTabIndex = NavTab.TASKS.ordinal },
                    onGoToTimetable = { selectedTabIndex = NavTab.TIMETABLE.ordinal },
                    onGoToStudy = { selectedTabIndex = NavTab.STUDY.ordinal },
                    onOpenImporter = { showImporter = true }
                )
                NavTab.TASKS -> TasksScreen(vm = vm)
                NavTab.TIMETABLE -> TimetableScreen(
                    vm = vm,
                    onOpenImporter = { showImporter = true }
                )
                NavTab.STUDY -> StudyScreen(vm = vm)
            }
        }
    }
}
