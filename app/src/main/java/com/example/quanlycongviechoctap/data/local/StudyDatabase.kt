package com.example.quanlycongviechoctap.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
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
    version = 3,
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
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3).build().also { instance = it }
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN reminderMinutes INTEGER")
                db.execSQL("ALTER TABLE tasks ADD COLUMN notifiedReminderKey TEXT")
            }
        }

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE plan_entries ADD COLUMN stepId INTEGER " +
                        "REFERENCES steps(id) ON UPDATE NO ACTION ON DELETE CASCADE"
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS index_plan_entries_stepId " +
                        "ON plan_entries(stepId)"
                )
            }
        }
    }
}
