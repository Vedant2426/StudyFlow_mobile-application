# StudyFlow Mobile

A **100% offline** native Android study planner built with **Kotlin**, **Jetpack Compose (Material 3)**, and local **SQLite**. No internet permission, no cloud services, no JavaScript runtime.

## Features
- **Offline First**: Zero `INTERNET` permission in `AndroidManifest.xml` — all data lives on-device in `studyflow.db`.
- **Dashboard**: Greeting, overdue alerts, completion progress, today's classes, local-timezone study streak, reminder lead-time controls, test alarm button, and Light/Dark/System theme switcher.
- **Tasks**: Search, filter (All / Pending / Done), sort (Due / Priority / Recent), due date picker, priority badges, and overdue highlighting.
- **Timetable + Excel/CSV/Table Import**: Weekly schedule with NOW/NEXT/DONE status, conflict detection, per-class alarm toggles, and a built-in zero-dependency **`.xlsx` / `.csv` / `.tsv` / pasted-table** importer (supports both row format and grid format).
- **Reliable Exact Alarms**: Uses `AlarmManager.setExactAndAllowWhileIdle` with `ClassAlarmReceiver`, `TimerAlarmReceiver`, and `BootReceiver` (reschedules on reboot, time, or timezone changes).
- **Focus Timer**: Pomodoro countdown with presets, background exact alarm completion notification, persistence across app restarts, and session history.

## Build & Run
Open this folder in **Android Studio** and press **Run**, or build via Gradle:

```bash
JAVA_HOME=/snap/android-studio/current/jbr ./gradlew assembleDebug
```
