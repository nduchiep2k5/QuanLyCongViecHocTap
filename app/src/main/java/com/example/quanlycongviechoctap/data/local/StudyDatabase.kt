package com.example.quanlycongviechoctap.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.quanlycongviechoctap.data.local.dao.PlanEntryDao
import com.example.quanlycongviechoctap.data.local.dao.StepDao
import com.example.quanlycongviechoctap.data.local.dao.SubjectDao
import com.example.quanlycongviechoctap.data.local.dao.TaskDao
import com.example.quanlycongviechoctap.data.local.entity.PlanEntryEntity
import com.example.quanlycongviechoctap.data.local.entity.StepEntity
import com.example.quanlycongviechoctap.data.local.entity.SubjectEntity
import com.example.quanlycongviechoctap.data.local.entity.TaskEntity

@Database(
    entities = [SubjectEntity::class, TaskEntity::class, StepEntity::class, PlanEntryEntity::class],
    version = 1,
    exportSchema = false
)
abstract class StudyDatabase : RoomDatabase() {
    abstract fun subjectDao(): SubjectDao
    abstract fun taskDao(): TaskDao
    abstract fun stepDao(): StepDao
    abstract fun planEntryDao(): PlanEntryDao

    companion object {
        @Volatile
        private var instance: StudyDatabase? = null

        fun getDatabase(context: Context): StudyDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    StudyDatabase::class.java,
                    "study_planner.db"
                ).build().also { instance = it }
            }
        }
    }
}
