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
import com.example.quanlycongviechoctap.data.local.dao.SyncOperationDao
import com.example.quanlycongviechoctap.data.local.dao.SyncStateDao
import com.example.quanlycongviechoctap.data.local.dao.LegacyImportStateDao
import com.example.quanlycongviechoctap.data.local.dao.LegacyTransferClaimDao
import com.example.quanlycongviechoctap.data.local.entity.PlanEntryEntity
import com.example.quanlycongviechoctap.data.local.entity.StepEntity
import com.example.quanlycongviechoctap.data.local.entity.SubjectEntity
import com.example.quanlycongviechoctap.data.local.entity.TaskEntity
import com.example.quanlycongviechoctap.data.local.entity.SyncOperationEntity
import com.example.quanlycongviechoctap.data.local.entity.SyncStateEntity
import com.example.quanlycongviechoctap.data.local.entity.LegacyImportStateEntity
import com.example.quanlycongviechoctap.data.local.entity.LegacyTransferClaimEntity
import java.util.UUID

@Database(
    entities = [
        SubjectEntity::class, TaskEntity::class, StepEntity::class, PlanEntryEntity::class,
        SyncOperationEntity::class, SyncStateEntity::class, LegacyImportStateEntity::class,
        LegacyTransferClaimEntity::class
    ],
    version = 5,
    exportSchema = false
)
abstract class StudyDatabase : RoomDatabase() {
    abstract fun subjectDao(): SubjectDao
    abstract fun taskDao(): TaskDao
    abstract fun stepDao(): StepDao
    abstract fun planEntryDao(): PlanEntryDao
    abstract fun syncOperationDao(): SyncOperationDao
    abstract fun syncStateDao(): SyncStateDao
    abstract fun legacyImportStateDao(): LegacyImportStateDao
    abstract fun legacyTransferClaimDao(): LegacyTransferClaimDao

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
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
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

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""CREATE TABLE IF NOT EXISTS `sync_operations` (
                    `queueId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `operationId` TEXT NOT NULL,
                    `entityType` TEXT NOT NULL,
                    `operationType` TEXT NOT NULL,
                    `syncId` TEXT NOT NULL,
                    `baseVersion` INTEGER NOT NULL,
                    `contentJson` TEXT NOT NULL,
                    `state` TEXT NOT NULL,
                    `serverSnapshotJson` TEXT,
                    `serverVersion` INTEGER,
                    `importBatchId` TEXT,
                    `lastError` TEXT,
                    `createdAtMillis` INTEGER NOT NULL
                )""".trimIndent())
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_sync_operations_operationId` ON `sync_operations` (`operationId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_sync_operations_entityType_syncId` ON `sync_operations` (`entityType`, `syncId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_sync_operations_state` ON `sync_operations` (`state`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_sync_operations_importBatchId` ON `sync_operations` (`importBatchId`)")
                db.execSQL("""CREATE TABLE IF NOT EXISTS `sync_state` (
                    `id` INTEGER NOT NULL,
                    `initialPullCompleted` INTEGER NOT NULL,
                    `isSyncing` INTEGER NOT NULL,
                    `lastSuccessMillis` INTEGER,
                    `lastError` TEXT,
                    PRIMARY KEY(`id`)
                )""".trimIndent())
                db.execSQL("""CREATE TABLE IF NOT EXISTS `legacy_import_state` (
                    `id` INTEGER NOT NULL,
                    `importId` TEXT NOT NULL,
                    `sourceProfileKey` TEXT NOT NULL,
                    `status` TEXT NOT NULL,
                    `expectedSubjectsJson` TEXT NOT NULL,
                    `expectedTasksJson` TEXT NOT NULL,
                    `sourceVersionsJson` TEXT NOT NULL,
                    `expectedOperationCount` INTEGER NOT NULL,
                    `acknowledgedOperationCount` INTEGER NOT NULL,
                    `lastError` TEXT,
                    `updatedAtMillis` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )""".trimIndent())
                db.execSQL("""CREATE TABLE IF NOT EXISTS `legacy_transfer_claims` (
                    `claimKey` TEXT NOT NULL,
                    `syncId` TEXT NOT NULL,
                    `entityType` TEXT NOT NULL,
                    `ownerProfileKey` TEXT NOT NULL,
                    `claimedAtMillis` INTEGER NOT NULL,
                    PRIMARY KEY(`claimKey`)
                )""".trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_legacy_transfer_claims_syncId_entityType` ON `legacy_transfer_claims` (`syncId`, `entityType`)")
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
