package com.example.quanlycongviechoctap.data

import com.example.quanlycongviechoctap.data.local.dao.PlanEntryDao
import com.example.quanlycongviechoctap.data.local.dao.StepDao
import com.example.quanlycongviechoctap.data.local.dao.SubjectDao
import com.example.quanlycongviechoctap.data.local.dao.TaskDao
import com.example.quanlycongviechoctap.data.local.entity.PlanEntryEntity
import com.example.quanlycongviechoctap.data.local.entity.StepEntity
import com.example.quanlycongviechoctap.data.local.entity.SubjectEntity
import com.example.quanlycongviechoctap.data.local.entity.TaskEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

data class StudyOverview(
    val subjectCount: Int = 0,
    val taskCount: Int = 0,
    val stepCount: Int = 0,
    val planEntryCount: Int = 0
)

class StudyRepository(
    private val subjectDao: SubjectDao,
    private val taskDao: TaskDao,
    private val stepDao: StepDao,
    private val planEntryDao: PlanEntryDao
) {
    fun observeOverview(): Flow<StudyOverview> = combine(
        subjectDao.observeCount(),
        taskDao.observeCount(),
        stepDao.observeCount(),
        planEntryDao.observeCount()
    ) { subjects, tasks, steps, planEntries ->
        StudyOverview(
            subjectCount = subjects,
            taskCount = tasks,
            stepCount = steps,
            planEntryCount = planEntries
        )
    }

    fun observeSubjects() = subjectDao.observeAll()
    fun observeAllTasks() = taskDao.observeAll()
    fun observeTasks(subjectId: Long) = taskDao.observeBySubject(subjectId)
    suspend fun countTasksForSubject(subjectId: Long) = taskDao.countBySubject(subjectId)
    fun observeSteps(taskId: Long) = stepDao.observeByTask(taskId)
    fun observePlanEntries(taskId: Long) = planEntryDao.observeByTask(taskId)

    suspend fun saveSubject(subject: SubjectEntity) = subjectDao.save(subject)
    suspend fun saveTask(task: TaskEntity) = taskDao.save(task)
    suspend fun saveStep(step: StepEntity) = stepDao.save(step)
    suspend fun savePlanEntry(planEntry: PlanEntryEntity) = planEntryDao.save(planEntry)

    suspend fun deleteSubject(id: Long) = subjectDao.deleteById(id)
    suspend fun deleteTask(id: Long) = taskDao.deleteById(id)
    suspend fun deleteStep(id: Long) = stepDao.deleteById(id)
    suspend fun deletePlanEntry(id: Long) = planEntryDao.deleteById(id)
}
