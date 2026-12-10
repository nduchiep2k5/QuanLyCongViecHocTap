package com.example.quanlycongviechoctap

import android.app.Application
import com.example.quanlycongviechoctap.data.StudyRepository
import com.example.quanlycongviechoctap.data.local.StudyDatabase

class StudyApplication : Application() {
    val repository: StudyRepository by lazy {
        val database = StudyDatabase.getDatabase(this)
        StudyRepository(
            database = database,
            subjectDao = database.subjectDao(),
            taskDao = database.taskDao(),
            stepDao = database.stepDao(),
            planEntryDao = database.planEntryDao()
        )
    }
}
