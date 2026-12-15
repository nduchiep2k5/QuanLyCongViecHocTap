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
import java.util.UUID

@Database(
    entities = [SubjectEntity::class, TaskEntity::class, StepEntity::class, PlanEntryEntity::class],
    version = 4,
    exportSchema = false
)
abstract class StudyDatabase : RoomDatabase() {
    abstract fun subjectDao(): SubjectDao
    abstract fun taskDao(): TaskDao
    abstract fun stepDao(): StepDao
    abstract fun planEntryDao(): PlanEntryDao

    companion object {
        private val instances = mutableMapOf<String, StudyDatabase>()

        fun getDatabase(context: Context): StudyDatabase =
            getDatabase(context, StudyProfile.GUEST)

        fun getDatabase(context: Context, profile: StudyProfile): StudyDatabase =
            synchronized(instances) {
                instances[profile.storageKey] ?: Room.databaseBuilder(
                    context.applicationContext,
                    StudyDatabase::class.java,
                    profile.databaseName
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .build()
                    .also { instances[profile.storageKey] = it }
            }

        fun closeDatabase(profile: StudyProfile) {
            synchronized(instances) {
                instances.remove(profile.storageKey)?.close()
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN reminderMinutes INTEGER")
                db.execSQL("ALTER TABLE tasks ADD COLUMN notifiedReminderKey TEXT")
            }
        }

        val MIGRATION_1_2 = object : Migration(1, 2) {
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

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE subjects ADD COLUMN syncId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE subjects ADD COLUMN syncVersion INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE tasks ADD COLUMN syncId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE tasks ADD COLUMN syncVersion INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE steps ADD COLUMN syncId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE plan_entries ADD COLUMN syncId TEXT NOT NULL DEFAULT ''")

                assignSyncIds(db, "subjects")
                assignSyncIds(db, "tasks")
                assignSyncIds(db, "steps")
                assignSyncIds(db, "plan_entries")

                listOf("subjects", "tasks", "steps", "plan_entries").forEach { table ->
                    db.execSQL(
                        "CREATE UNIQUE INDEX IF NOT EXISTS `index_${table}_syncId` " +
                            "ON `$table` (`syncId`)"
                    )
                }
            }
        }

        private fun assignSyncIds(db: SupportSQLiteDatabase, table: String) {
            // Table names are fixed above. UUIDs are generated in Kotlin for canonical UUID format.
            db.query("SELECT id FROM `$table`").use { rows ->
                val update = db.compileStatement("UPDATE `$table` SET syncId = ? WHERE id = ?")
                while (rows.moveToNext()) {
                    update.bindString(1, UUID.randomUUID().toString())
                    update.bindLong(2, rows.getLong(0))
                    update.executeUpdateDelete()
                    update.clearBindings()
                }
            }
        }
    }
}
