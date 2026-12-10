package com.example.quanlycongviechoctap.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.quanlycongviechoctap.StudyApplication
import com.example.quanlycongviechoctap.data.StudyOverview
import com.example.quanlycongviechoctap.data.local.entity.SubjectEntity
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class StudyViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = (application as StudyApplication).repository

    val overview = repository.observeOverview()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = StudyOverview()
        )

    val subjects = repository.observeSubjects()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    fun saveSubject(name: String, subjectId: Long? = null): Boolean {
        val trimmedName = name.trim()
        if (trimmedName.isEmpty()) return false

        viewModelScope.launch {
            repository.saveSubject(
                SubjectEntity(
                    id = subjectId ?: 0L,
                    subjectName = trimmedName
                )
            )
        }
        return true
    }

    suspend fun countTasksForSubject(subjectId: Long): Int =
        repository.countTasksForSubject(subjectId)

    fun deleteSubject(subjectId: Long) {
        viewModelScope.launch {
            repository.deleteSubject(subjectId)
        }
    }
}
