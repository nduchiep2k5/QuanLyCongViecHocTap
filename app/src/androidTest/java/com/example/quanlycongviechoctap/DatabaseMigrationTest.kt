package com.example.quanlycongviechoctap

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.quanlycongviechoctap.data.local.StudyDatabase
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class DatabaseMigrationTest {
    @Test fun version1UpgradeThroughCurrentSchemaPreservesOldTaskStepAndPlan() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "migration-v1-${UUID.randomUUID()}.db"
        val file = context.getDatabasePath(name)
        file.parentFile!!.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { old ->
            old.execSQL("CREATE TABLE `subjects` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectName` TEXT NOT NULL, `colorHex` TEXT NOT NULL)")
            old.execSQL("CREATE TABLE `tasks` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `title` TEXT NOT NULL, `description` TEXT NOT NULL, `dueAtMillis` INTEGER, `priority` INTEGER NOT NULL, `status` TEXT NOT NULL, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
            old.execSQL("CREATE INDEX `index_tasks_subjectId` ON `tasks` (`subjectId`)")
            old.execSQL("CREATE TABLE `steps` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `taskId` INTEGER NOT NULL, `title` TEXT NOT NULL, `position` INTEGER NOT NULL, `isCompleted` INTEGER NOT NULL, FOREIGN KEY(`taskId`) REFERENCES `tasks`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
            old.execSQL("CREATE INDEX `index_steps_taskId` ON `steps` (`taskId`)")
            old.execSQL("CREATE TABLE `plan_entries` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `taskId` INTEGER NOT NULL, `plannedStartMillis` INTEGER NOT NULL, `plannedEndMillis` INTEGER NOT NULL, `note` TEXT NOT NULL, FOREIGN KEY(`taskId`) REFERENCES `tasks`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
            old.execSQL("CREATE INDEX `index_plan_entries_taskId` ON `plan_entries` (`taskId`)")
            old.execSQL("INSERT INTO subjects VALUES (1, 'Android', '#5146E5')")
            old.execSQL("INSERT INTO tasks VALUES (1, 1, 'Bài tập lớn', 'Dữ liệu cũ', 1800000000000, 2, 'IN_PROGRESS')")
            old.execSQL("INSERT INTO steps VALUES (1, 1, 'Phân tích yêu cầu', 0, 1)")
            old.execSQL("INSERT INTO plan_entries VALUES (1, 1, 1700000000000, 1700086400000, 'Lịch cũ')")
            old.version = 1
        }
        val db = Room.databaseBuilder(context, StudyDatabase::class.java, name)
            .addMigrations(
                StudyDatabase.MIGRATION_1_2,
                StudyDatabase.MIGRATION_2_3,
                StudyDatabase.MIGRATION_3_4,
                StudyDatabase.MIGRATION_4_5
            ).build()
        try {
            val task = db.taskDao().getById(1)!!
            assertEquals("Bài tập lớn", task.title)
            assertEquals("Dữ liệu cũ", task.description)
            assertEquals(2, task.priority)
            assertNull(task.reminderMinutes)
            assertEquals("Phân tích yêu cầu", db.stepDao().getByTask(1).single().title)
            val oldPlan = db.planEntryDao().observeByTask(1).first().single()
            assertEquals("Lịch cũ", oldPlan.note)
            assertNull(oldPlan.stepId)
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test fun version2UpgradePreservesRelationsAndDefaultsRemindersOff() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "migration-${UUID.randomUUID()}.db"
        val file = context.getDatabasePath(name)
        file.parentFile!!.mkdirs()
        // Frozen version 2 schema, before reminder columns existed.
        SQLiteDatabase.openOrCreateDatabase(file, null).use { old ->
            old.execSQL("CREATE TABLE IF NOT EXISTS `subjects` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectName` TEXT NOT NULL, `colorHex` TEXT NOT NULL)")
            old.execSQL("CREATE TABLE IF NOT EXISTS `tasks` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `title` TEXT NOT NULL, `description` TEXT NOT NULL, `dueAtMillis` INTEGER, `priority` INTEGER NOT NULL, `status` TEXT NOT NULL, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
            old.execSQL("CREATE INDEX IF NOT EXISTS `index_tasks_subjectId` ON `tasks` (`subjectId`)")
            old.execSQL("CREATE TABLE IF NOT EXISTS `steps` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `taskId` INTEGER NOT NULL, `title` TEXT NOT NULL, `position` INTEGER NOT NULL, `isCompleted` INTEGER NOT NULL, FOREIGN KEY(`taskId`) REFERENCES `tasks`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
            old.execSQL("CREATE INDEX IF NOT EXISTS `index_steps_taskId` ON `steps` (`taskId`)")
            old.execSQL("CREATE TABLE IF NOT EXISTS `plan_entries` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `taskId` INTEGER NOT NULL, `plannedStartMillis` INTEGER NOT NULL, `plannedEndMillis` INTEGER NOT NULL, `note` TEXT NOT NULL, `stepId` INTEGER, FOREIGN KEY(`taskId`) REFERENCES `tasks`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , FOREIGN KEY(`stepId`) REFERENCES `steps`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
            old.execSQL("CREATE INDEX IF NOT EXISTS `index_plan_entries_taskId` ON `plan_entries` (`taskId`)")
            old.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_plan_entries_stepId` ON `plan_entries` (`stepId`)")
            old.execSQL("INSERT INTO subjects VALUES (1, 'Toán', '#5146E5')")
            old.execSQL("INSERT INTO tasks VALUES (1, 1, 'Bài tập', '', 1800000000000, 1, 'IN_PROGRESS')")
            old.execSQL("INSERT INTO steps VALUES (1, 1, 'Đọc', 0, 1)")
            old.execSQL("INSERT INTO steps VALUES (2, 1, 'Làm', 1, 0)")
            old.execSQL("INSERT INTO plan_entries VALUES (1, 1, 100, 200, '', 1)")
            old.version = 2
        }
        val db = Room.databaseBuilder(context, StudyDatabase::class.java, name)
            .addMigrations(
                StudyDatabase.MIGRATION_2_3,
                StudyDatabase.MIGRATION_3_4,
                StudyDatabase.MIGRATION_4_5
            ).build()
        try {
            val task = db.taskDao().getById(1)!!
            assertEquals("Bài tập", task.title)
            assertNull(task.reminderMinutes)
            assertNull(task.notifiedReminderKey)
            assertEquals(2, db.stepDao().getByTask(1).size)
            assertEquals("Đọc", db.planEntryDao().observeWithStepsByTask(1).first().single().stepTitle)
            db.subjectDao().deleteById(1)
            assertNull(db.taskDao().getById(1))
            assertTrue(db.stepDao().getByTask(1).isEmpty())
            assertTrue(db.planEntryDao().observeByTask(1).first().isEmpty())
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test fun version3UpgradePreservesRowsRelationsReminderAndStableSyncIds() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "migration-v3-${UUID.randomUUID()}.db"
        val file = context.getDatabasePath(name)
        file.parentFile!!.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { old ->
            old.execSQL("CREATE TABLE `subjects` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectName` TEXT NOT NULL, `colorHex` TEXT NOT NULL)")
            old.execSQL("CREATE TABLE `tasks` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `title` TEXT NOT NULL, `description` TEXT NOT NULL, `dueAtMillis` INTEGER, `priority` INTEGER NOT NULL, `status` TEXT NOT NULL, `reminderMinutes` INTEGER, `notifiedReminderKey` TEXT, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
            old.execSQL("CREATE INDEX `index_tasks_subjectId` ON `tasks` (`subjectId`)")
            old.execSQL("CREATE TABLE `steps` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `taskId` INTEGER NOT NULL, `title` TEXT NOT NULL, `position` INTEGER NOT NULL, `isCompleted` INTEGER NOT NULL, FOREIGN KEY(`taskId`) REFERENCES `tasks`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
            old.execSQL("CREATE INDEX `index_steps_taskId` ON `steps` (`taskId`)")
            old.execSQL("CREATE TABLE `plan_entries` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `taskId` INTEGER NOT NULL, `plannedStartMillis` INTEGER NOT NULL, `plannedEndMillis` INTEGER NOT NULL, `note` TEXT NOT NULL, `stepId` INTEGER, FOREIGN KEY(`taskId`) REFERENCES `tasks`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(`stepId`) REFERENCES `steps`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
            old.execSQL("CREATE INDEX `index_plan_entries_taskId` ON `plan_entries` (`taskId`)")
            old.execSQL("CREATE UNIQUE INDEX `index_plan_entries_stepId` ON `plan_entries` (`stepId`)")
            old.execSQL("INSERT INTO subjects VALUES (1, 'Android', '#5146E5')")
            old.execSQL("INSERT INTO tasks VALUES (10, 1, 'Bài tập lớn', 'Mô tả cũ', 1800000000000, 2, 'IN_PROGRESS', 60, 'legacy-reminder-key')")
            old.execSQL("INSERT INTO tasks VALUES (11, 1, 'Bài đọc', '', 1800000001000, 0, 'TODO', NULL, NULL)")
            old.execSQL("INSERT INTO steps VALUES (20, 10, 'Phân tích', 0, 1)")
            old.execSQL("INSERT INTO steps VALUES (21, 10, 'Thiết kế', 1, 0)")
            old.execSQL("INSERT INTO steps VALUES (22, 11, 'Đọc chương 1', 0, 0)")
            old.execSQL("INSERT INTO plan_entries VALUES (30, 10, 1700000000000, 1700086400000, 'Lịch lịch sử', NULL)")
            old.version = 3
        }

        fun openCurrent() = Room.databaseBuilder(context, StudyDatabase::class.java, name)
            .addMigrations(
                StudyDatabase.MIGRATION_1_2,
                StudyDatabase.MIGRATION_2_3,
                StudyDatabase.MIGRATION_3_4,
                StudyDatabase.MIGRATION_4_5
            ).build()

        var db = openCurrent()
        try {
            assertEquals(1, db.subjectDao().observeCount().first())
            assertEquals(2, db.taskDao().observeCount().first())
            assertEquals(3, db.stepDao().observeCount().first())
            assertEquals(1, db.planEntryDao().observeCount().first())
            assertEquals("Bài tập lớn", db.taskDao().getById(10)!!.title)
            assertEquals("Mô tả cũ", db.taskDao().getById(10)!!.description)
            assertEquals(60, db.taskDao().getById(10)!!.reminderMinutes)
            assertEquals("legacy-reminder-key", db.taskDao().getById(10)!!.notifiedReminderKey)
            assertEquals(listOf("Phân tích", "Thiết kế"), db.stepDao().getByTask(10).map { it.title })
            val historicalPlan = db.planEntryDao().getByTask(10).single()
            assertEquals("Lịch lịch sử", historicalPlan.note)
            assertNull(historicalPlan.stepId)

            val idsBeforeRestart = buildList {
                add(db.subjectDao().getById(1)!!.syncId)
                add(db.taskDao().getById(10)!!.syncId)
                add(db.taskDao().getById(11)!!.syncId)
                addAll(db.stepDao().getByTask(10).map { it.syncId })
                addAll(db.stepDao().getByTask(11).map { it.syncId })
                add(historicalPlan.syncId)
            }
            assertEquals(idsBeforeRestart.size, idsBeforeRestart.toSet().size)
            assertTrue(idsBeforeRestart.all { id ->
                id.isNotBlank() && runCatching { UUID.fromString(id) }.isSuccess
            })
            assertEquals(0L, db.subjectDao().getById(1)!!.syncVersion)
            assertEquals(0L, db.taskDao().getById(10)!!.syncVersion)
            db.close()

            db = openCurrent()
            val idsAfterRestart = buildList {
                add(db.subjectDao().getById(1)!!.syncId)
                add(db.taskDao().getById(10)!!.syncId)
                add(db.taskDao().getById(11)!!.syncId)
                addAll(db.stepDao().getByTask(10).map { it.syncId })
                addAll(db.stepDao().getByTask(11).map { it.syncId })
                add(db.planEntryDao().getByTask(10).single().syncId)
            }
            assertEquals(idsBeforeRestart, idsAfterRestart)
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
    }

    @Test fun version4UpgradeCreatesOutboxWithoutChangingExistingData() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "migration-v4-${UUID.randomUUID()}.db"
        val file = context.getDatabasePath(name)
        file.parentFile!!.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { old ->
            old.execSQL("CREATE TABLE `subjects` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectName` TEXT NOT NULL, `colorHex` TEXT NOT NULL, `syncId` TEXT NOT NULL DEFAULT '', `syncVersion` INTEGER NOT NULL DEFAULT 0)")
            old.execSQL("CREATE UNIQUE INDEX `index_subjects_syncId` ON `subjects` (`syncId`)")
            old.execSQL("CREATE TABLE `tasks` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `title` TEXT NOT NULL, `description` TEXT NOT NULL, `dueAtMillis` INTEGER, `priority` INTEGER NOT NULL, `status` TEXT NOT NULL, `reminderMinutes` INTEGER, `notifiedReminderKey` TEXT, `syncId` TEXT NOT NULL DEFAULT '', `syncVersion` INTEGER NOT NULL DEFAULT 0, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
            old.execSQL("CREATE INDEX `index_tasks_subjectId` ON `tasks` (`subjectId`)")
            old.execSQL("CREATE UNIQUE INDEX `index_tasks_syncId` ON `tasks` (`syncId`)")
            old.execSQL("CREATE TABLE `steps` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `taskId` INTEGER NOT NULL, `title` TEXT NOT NULL, `position` INTEGER NOT NULL, `isCompleted` INTEGER NOT NULL, `syncId` TEXT NOT NULL DEFAULT '', FOREIGN KEY(`taskId`) REFERENCES `tasks`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
            old.execSQL("CREATE INDEX `index_steps_taskId` ON `steps` (`taskId`)")
            old.execSQL("CREATE UNIQUE INDEX `index_steps_syncId` ON `steps` (`syncId`)")
            old.execSQL("CREATE TABLE `plan_entries` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `taskId` INTEGER NOT NULL, `plannedStartMillis` INTEGER NOT NULL, `plannedEndMillis` INTEGER NOT NULL, `note` TEXT NOT NULL, `stepId` INTEGER, `syncId` TEXT NOT NULL DEFAULT '', FOREIGN KEY(`taskId`) REFERENCES `tasks`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(`stepId`) REFERENCES `steps`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
            old.execSQL("CREATE INDEX `index_plan_entries_taskId` ON `plan_entries` (`taskId`)")
            old.execSQL("CREATE UNIQUE INDEX `index_plan_entries_stepId` ON `plan_entries` (`stepId`)")
            old.execSQL("CREATE UNIQUE INDEX `index_plan_entries_syncId` ON `plan_entries` (`syncId`)")
            old.execSQL("INSERT INTO subjects VALUES (1, 'Môn cũ', '#5146E5', '11111111-1111-4111-8111-111111111111', 0)")
            old.execSQL("INSERT INTO tasks VALUES (2, 1, 'Nhiệm vụ cũ', '', NULL, 0, 'TODO', NULL, NULL, '22222222-2222-4222-8222-222222222222', 0)")
            old.version = 4
        }
        val db = Room.databaseBuilder(context, StudyDatabase::class.java, name)
            .addMigrations(StudyDatabase.MIGRATION_4_5).build()
        try {
            assertEquals("Môn cũ", db.subjectDao().getById(1)!!.subjectName)
            assertEquals("Nhiệm vụ cũ", db.taskDao().getById(2)!!.title)
            assertEquals(0, db.syncOperationDao().pendingCount())
            assertNull(db.syncStateDao().get())
            db.syncStateDao().ensure()
            assertFalse(db.syncStateDao().get()!!.initialPullCompleted)
        } finally { db.close(); context.deleteDatabase(name) }
    }
}
