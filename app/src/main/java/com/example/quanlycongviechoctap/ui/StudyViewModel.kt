package com.example.quanlycongviechoctap.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.quanlycongviechoctap.StudyApplication
import com.example.quanlycongviechoctap.data.StudyOverview
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn

class StudyViewModel(application: Application) : AndroidViewModel(application) {
    val overview = (application as StudyApplication).repository
        .observeOverview()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = StudyOverview()
        )
}
