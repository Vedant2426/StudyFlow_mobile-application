package com.vedantawachar22.studyflow

import android.app.Application
import com.vedantawachar22.studyflow.alarm.AlarmScheduler
import com.vedantawachar22.studyflow.data.StudyFlowRepository

class StudyFlowApp : Application() {
    lateinit var repository: StudyFlowRepository
        private set

    override fun onCreate() {
        super.onCreate()
        AlarmScheduler.createNotificationChannels(this)
        repository = StudyFlowRepository(this)
    }
}
