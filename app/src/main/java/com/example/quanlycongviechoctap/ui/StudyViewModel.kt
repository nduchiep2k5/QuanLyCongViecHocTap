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
import com.example.quanlycongviechoctap.data.StudyRepository
import com.example.quanlycongviechoctap.data.local.StudyProfile
import com.example.quanlycongviechoctap.data.local.entity.StepEntity
import com.example.quanlycongviechoctap.data.local.entity.SubjectEntity
import com.example.quanlycongviechoctap.data.local.entity.TaskEntity
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import java.time.Instant

data class ProfileBoundStepSuggestions(val profileKey: String, val titles: List<String>)

@OptIn(ExperimentalCoroutinesApi::class)
class StudyViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as StudyApplication
    private val profileSession = app.profileSession
    private val aiStudyClient = app.aiStudyServiceProvider()
    private val studyPlanGenerator = StudyPlanGenerator()

    private fun <T> observeForActiveProfile(
        initial: T,
        source: (StudyRepository) -> Flow<T>
    ): Flow<T> = profileSession.activeProfile.flatMapLatest { profile ->
        flow {
            emit(initial)
            emitAll(source(app.repositoryFor(profile)))
        }
    }

    private fun currentProfile() = profileSession.current

    private fun requireCurrentProfile(profile: StudyProfile) {
        if (profileSession.current != profile) throw CancellationException("Study profile changed")
    }

    val overview = observeForActiveProfile(StudyOverview(), StudyRepository::observeOverview)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = StudyOverview()
        )

    val subjects = observeForActiveProfile(emptyList(), StudyRepository::observeSubjects)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    val tasks = observeForActiveProfile(emptyList(), StudyRepository::observeAllTasks)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    val taskProgress = observeForActiveProfile(emptyList(), StudyRepository::observeTaskProgress)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList<TaskProgressSummary>()
        )

    fun saveSubject(name: String, subjectId: Long? = null): Boolean {
        val trimmedName = name.trim()
        if (trimmedName.isEmpty()) return false

        val repository = app.repositoryFor(currentProfile())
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

        val repository = app.repositoryFor(currentProfile())
        viewModelScope.launch {
            repository.saveTask(task.copy(title = trimmedTitle, description = task.description.trim()))
        }
        return true
    }

    fun saveStep(step: StepEntity): Boolean {
        val title = step.title.trim()
        if (step.taskId <= 0L || title.isEmpty()) return false
        val repository = app.repositoryFor(currentProfile())
        viewModelScope.launch {
            repository.saveStep(step.copy(title = title))
        }
        return true
    }

    fun observeSteps(taskId: Long) = profileSession.activeProfile.flatMapLatest { profile ->
        flow {
            emit(emptyList())
            emitAll(app.repositoryFor(profile).observeSteps(taskId))
        }
    }

    fun observePlanEntries(taskId: Long) = profileSession.activeProfile.flatMapLatest { profile ->
        flow {
            emit(emptyList())
            emitAll(app.repositoryFor(profile).observePlanEntries(taskId))
        }
    }

    suspend fun proposeStudyPlan(
        taskId: Long,
        maxStepsPerDay: Int
    ): StudyPlanProposal {
        val profile = currentProfile()
        val repository = app.repositoryFor(profile)
        val feasibility = repository.proposeStudyPlan(taskId, maxStepsPerDay)
        requireCurrentProfile(profile)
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
        requireCurrentProfile(profile)
        return studyPlanGenerator.withAiAssignments(feasibility, assignments)
            ?.copy(profileKey = profile.storageKey)
            ?: throw AiServiceException("AI returned an invalid plan")
    }

    suspend fun suggestTaskSteps(taskId: Long): ProfileBoundStepSuggestions {
        val profile = currentProfile()
        val repository = app.repositoryFor(profile)
        val task = repository.getTaskById(taskId) ?: throw AiServiceException("Task no longer exists")
        val subject = repository.getSubjectById(task.subjectId)
            ?: throw AiServiceException("Subject no longer exists")
        val titles = aiStudyClient.suggestSteps(
            taskTitle = task.title,
            subject = subject.subjectName,
            description = task.description,
            existingSteps = repository.getSteps(taskId).map { it.title }
        )
        requireCurrentProfile(profile)
        return ProfileBoundStepSuggestions(profile.storageKey, titles)
    }

    suspend fun saveSuggestedSteps(taskId: Long, suggestions: ProfileBoundStepSuggestions): Int {
        val profile = runCatching { StudyProfile.fromStorageKey(suggestions.profileKey) }
            .getOrNull() ?: return 0
        if (profileSession.current != profile) return 0
        return app.repositoryFor(profile).saveSuggestedSteps(taskId, suggestions.titles)
    }

    suspend fun saveStudyPlan(
        proposal: StudyPlanProposal.Ready
    ): StudyPlanSaveResult {
        val profile = runCatching { StudyProfile.fromStorageKey(proposal.profileKey) }
            .getOrNull() ?: return StudyPlanSaveResult.StaleProposal
        if (profileSession.current != profile) return StudyPlanSaveResult.StaleProposal
        return app.repositoryFor(profile).saveStudyPlan(proposal)
    }

    fun setStepCompleted(stepId: Long, completed: Boolean) {
        val repository = app.repositoryFor(currentProfile())
        viewModelScope.launch { repository.setStepCompleted(stepId, completed) }
    }

    fun deleteStep(stepId: Long) {
        val repository = app.repositoryFor(currentProfile())
        viewModelScope.launch { repository.deleteStep(stepId) }
    }

    fun moveStep(stepId: Long, direction: Int) {
        val repository = app.repositoryFor(currentProfile())
        viewModelScope.launch { repository.moveStep(stepId, direction) }
    }

    fun setTaskManuallyCompleted(taskId: Long, completed: Boolean) {
        val repository = app.repositoryFor(currentProfile())
        viewModelScope.launch { repository.setTaskManuallyCompleted(taskId, completed) }
    }

    suspend fun countTasksForSubject(subjectId: Long): Int =
        app.repositoryFor(currentProfile()).countTasksForSubject(subjectId)

    fun deleteSubject(subjectId: Long) {
        val repository = app.repositoryFor(currentProfile())
        viewModelScope.launch {
            repository.deleteSubject(subjectId)
        }
    }

    fun deleteTask(taskId: Long) {
        val repository = app.repositoryFor(currentProfile())
        viewModelScope.launch {
            repository.deleteTask(taskId)
        }
    }
}
