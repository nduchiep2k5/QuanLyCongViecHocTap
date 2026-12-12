package com.example.quanlycongviechoctap.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.quanlycongviechoctap.StudyApplication
import com.example.quanlycongviechoctap.data.StudyOverview
import com.example.quanlycongviechoctap.data.AiServiceException
import com.example.quanlycongviechoctap.data.StudyPlanGenerator
import com.example.quanlycongviechoctap.data.StudyPlanProposal
import com.example.quanlycongviechoctap.data.StudyPlanSaveResult
import com.example.quanlycongviechoctap.data.TaskProgressSummary
import com.example.quanlycongviechoctap.data.local.entity.StepEntity
import com.example.quanlycongviechoctap.data.local.entity.SubjectEntity
import com.example.quanlycongviechoctap.data.local.entity.TaskEntity
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant

class StudyViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = (application as StudyApplication).repository
    private val aiStudyClient = (application as StudyApplication).aiStudyServiceProvider()
    private val studyPlanGenerator = StudyPlanGenerator()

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

    val tasks = repository.observeAllTasks()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    val taskProgress = repository.observeTaskProgress()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList<TaskProgressSummary>()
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

    fun saveTask(task: TaskEntity): Boolean {
        val trimmedTitle = task.title.trim()
        if (task.subjectId <= 0L || trimmedTitle.isEmpty() || task.dueAtMillis == null) {
            return false
        }
        if (task.priority !in 0..2) return false

        viewModelScope.launch {
            repository.saveTask(task.copy(title = trimmedTitle, description = task.description.trim()))
        }
        return true
    }

    fun saveStep(step: StepEntity): Boolean {
        val title = step.title.trim()
        if (step.taskId <= 0L || title.isEmpty()) return false
        viewModelScope.launch {
            repository.saveStep(step.copy(title = title))
        }
        return true
    }

    fun observeSteps(taskId: Long) = repository.observeSteps(taskId)

    fun observePlanEntries(taskId: Long) = repository.observePlanEntries(taskId)

    suspend fun proposeStudyPlan(
        taskId: Long,
        maxStepsPerDay: Int
    ): StudyPlanProposal {
        val feasibility = repository.proposeStudyPlan(taskId, maxStepsPerDay)
        if (feasibility !is StudyPlanProposal.Ready) return feasibility
        val task = repository.getTaskById(taskId) ?: return StudyPlanProposal.TaskNotFound
        val dueAt = task.dueAtMillis ?: return StudyPlanProposal.NoDueDate
        val assignments = aiStudyClient.suggestPlan(
            taskTitle = task.title,
            today = feasibility.sourceDate,
            dueDate = Instant.ofEpochMilli(dueAt).atZone(feasibility.zoneId).toLocalDate(),
            dailyLimit = maxStepsPerDay,
            steps = feasibility.sourceSteps
        )
        return studyPlanGenerator.withAiAssignments(feasibility, assignments)
            ?: throw AiServiceException("AI returned an invalid plan")
    }

    suspend fun suggestTaskSteps(taskId: Long): List<String> {
        val task = repository.getTaskById(taskId) ?: throw AiServiceException("Task no longer exists")
        val subject = repository.getSubjectById(task.subjectId)
            ?: throw AiServiceException("Subject no longer exists")
        return aiStudyClient.suggestSteps(
            taskTitle = task.title,
            subject = subject.subjectName,
            description = task.description,
            existingSteps = repository.getSteps(taskId).map { it.title }
        )
    }

    suspend fun saveSuggestedSteps(taskId: Long, titles: List<String>): Int =
        repository.saveSuggestedSteps(taskId, titles)

    suspend fun saveStudyPlan(
        proposal: StudyPlanProposal.Ready
    ): StudyPlanSaveResult = repository.saveStudyPlan(proposal)

    fun setStepCompleted(stepId: Long, completed: Boolean) {
        viewModelScope.launch { repository.setStepCompleted(stepId, completed) }
    }

    fun deleteStep(stepId: Long) {
        viewModelScope.launch { repository.deleteStep(stepId) }
    }

    fun moveStep(stepId: Long, direction: Int) {
        viewModelScope.launch { repository.moveStep(stepId, direction) }
    }

    fun setTaskManuallyCompleted(taskId: Long, completed: Boolean) {
        viewModelScope.launch { repository.setTaskManuallyCompleted(taskId, completed) }
    }

    suspend fun countTasksForSubject(subjectId: Long): Int =
        repository.countTasksForSubject(subjectId)

    fun deleteSubject(subjectId: Long) {
        viewModelScope.launch {
            repository.deleteSubject(subjectId)
        }
    }

    fun deleteTask(taskId: Long) {
        viewModelScope.launch {
            repository.deleteTask(taskId)
        }
    }
}
