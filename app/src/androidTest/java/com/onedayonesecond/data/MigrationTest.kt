package com.onedayonesecond.data

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/**
 * Runs the real migrations on a real database, from version 4 with recaps already
 * written in the old layout, through version 6 and its tags table, version 7 and its
 * cycle and health tables, and version 8 (period days, workouts, the summary so far), and checks Room
 * accepts the result.
 */
@RunWith(AndroidJUnit4::class)
class MigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)

    private val quoteDate = LocalDate.of(2026, 11, 15)
    private val entryDate = LocalDate.of(2026, 11, 14)

    private fun seedVersion4(name: String) {
        helper.createDatabase(name, 4).apply {
            execSQL(
                "INSERT INTO recaps (`key`, title, quote, quoteDate, json, createdAt) VALUES " +
                    "('week-2026-11-09', 'A quiet week', 'Tired today.', ${quoteDate.toEpochDay()}, " +
                    "'{\"note\":\"Rest counts.\",\"tries\":[\"Sleep\"]}', 123)",
            )
            execSQL(
                "INSERT INTO recaps (`key`, title, quote, quoteDate, json, createdAt) VALUES " +
                    "('month-2026-10', 'October', '', ${quoteDate.toEpochDay()}, '{}', 456)",
            )
            execSQL(
                "INSERT INTO entries (date, createdAt, type, text, mediaPath, placeName, processing) VALUES " +
                    "(${entryDate.toEpochDay()}, 1793500000000, 'WRITTEN', 'Coffee before work.', NULL, NULL, 'DONE')",
            )
            close()
        }
    }

    @Test
    fun recapsAlreadyWrittenBecomeLayoutOneAndEntriesGetUpdatedAt() {
        seedVersion4(DB)

        // Validates every table against app/schemas/.../5.json.
        val db = helper.runMigrationsAndValidate(DB, 5, true, AppDatabase.MIGRATION_4_5)

        db.query("SELECT `key`, title, schemaVersion, sourceHash, entryCount, previousJson FROM recaps ORDER BY `key` DESC").use { c ->
            assertEquals(2, c.count)
            c.moveToFirst()
            assertEquals("week-2026-11-09", c.getString(0))
            assertEquals("A quiet week", c.getString(1))
            assertEquals(1, c.getInt(2))
            assertEquals("", c.getString(3))
            assertEquals(0, c.getInt(4))
            assertTrue(c.isNull(5))
        }
        db.query("SELECT createdAt, updatedAt FROM entries").use { c ->
            c.moveToFirst()
            assertEquals(c.getLong(0), c.getLong(1))
        }
        db.close()
    }

    @Test
    fun theAppOpensTheMigratedDatabaseAndStillReadsOldRecaps() {
        seedVersion4(OPENED)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.databaseBuilder(context, AppDatabase::class.java, OPENED)
            .addMigrations(*AppDatabase.ALL_MIGRATIONS)
            .build()
        try {
            val recap = runBlocking { database.journalDao().recap("week-2026-11-09") }!!
            assertEquals(Recap.LAYOUT_V1, recap.schemaVersion)
            assertEquals(quoteDate, recap.quoteDate)
            assertNull(recap.previousJson)
            val entry = runBlocking { database.journalDao().allEntries() }.single()
            assertEquals(entry.createdAt, entry.updatedAt)
        } finally {
            database.close()
            context.deleteDatabase(OPENED)
        }
    }

    @Test
    fun everyMigrationFromTheFirstVersionStillRuns() {
        helper.createDatabase(FULL, 1).apply {
            execSQL("INSERT INTO clips (date, filePath, durationMs, createdAt) VALUES (20000, '/x.mp4', 1000, 1)")
            close()
        }
        helper.runMigrationsAndValidate(FULL, 9, true, *AppDatabase.ALL_MIGRATIONS).close()
    }

    @Test
    fun version6AddsAnEmptyTagsTableAndKeepsEveryEntry() {
        seedVersion4(TAGS)
        helper.runMigrationsAndValidate(TAGS, 5, true, AppDatabase.MIGRATION_4_5).close()

        // Validates every table, entry_tags and its two indices included, against 6.json.
        val db = helper.runMigrationsAndValidate(TAGS, 6, true, AppDatabase.MIGRATION_5_6)

        db.query("SELECT text FROM entries").use { c ->
            assertEquals(1, c.count)
            c.moveToFirst()
            assertEquals("Coffee before work.", c.getString(0))
        }
        db.query("SELECT COUNT(*) FROM entry_tags").use { c ->
            c.moveToFirst()
            assertEquals(0, c.getInt(0))
        }
        db.query("SELECT name FROM sqlite_master WHERE type = 'index' AND tbl_name = 'entry_tags' ORDER BY name").use { c ->
            val names = generateSequence { if (c.moveToNext()) c.getString(0) else null }.toList()
            assertEquals(listOf("index_entry_tags_entryId", "index_entry_tags_kind_value"), names)
        }
        db.close()
    }

    @Test
    fun version7AddsEmptyCycleAndHealthTablesAndKeepsEveryEntry() {
        seedVersion4(BODY)
        helper.runMigrationsAndValidate(BODY, 6, true, AppDatabase.MIGRATION_4_5, AppDatabase.MIGRATION_5_6).close()

        // Validates every table, cycle_days and health_days included, against 7.json.
        val db = helper.runMigrationsAndValidate(BODY, 7, true, AppDatabase.MIGRATION_6_7)

        db.query("SELECT text FROM entries").use { c ->
            assertEquals(1, c.count)
            c.moveToFirst()
            assertEquals("Coffee before work.", c.getString(0))
        }
        for (table in listOf("cycle_days", "health_days")) {
            db.query("SELECT COUNT(*) FROM $table").use { c ->
                c.moveToFirst()
                assertEquals(table, 0, c.getInt(0))
            }
        }
        db.close()
    }

    @Test
    fun version8AddsPeriodDaysWorkoutsAndSummariesAndKeepsEveryEntry() {
        seedVersion4(BODY8)
        helper.runMigrationsAndValidate(
            BODY8, 7, true, AppDatabase.MIGRATION_4_5, AppDatabase.MIGRATION_5_6, AppDatabase.MIGRATION_6_7,
        ).close()

        // Validates every table, period_days, workouts and so_far_summaries included, against 8.json.
        val db = helper.runMigrationsAndValidate(BODY8, 8, true, AppDatabase.MIGRATION_7_8)

        db.query("SELECT text FROM entries").use { c ->
            assertEquals(1, c.count)
            c.moveToFirst()
            assertEquals("Coffee before work.", c.getString(0))
        }
        for (table in listOf("period_days", "health_days", "workouts", "so_far_summaries")) {
            db.query("SELECT COUNT(*) FROM $table").use { c ->
                c.moveToFirst()
                assertEquals(table, 0, c.getInt(0))
            }
        }
        db.query("SELECT name FROM sqlite_master WHERE type = 'table' AND name = 'cycle_days'").use { c ->
            assertEquals("the old cycle table is gone", 0, c.count)
        }
        db.close()
    }

    @Test
    fun version9AddsTopicTablesAndAQuoteAndKeepsEveryTag() {
        seedVersion4(TOPICS9)
        helper.runMigrationsAndValidate(
            TOPICS9, 8, true, AppDatabase.MIGRATION_4_5, AppDatabase.MIGRATION_5_6, AppDatabase.MIGRATION_6_7, AppDatabase.MIGRATION_7_8,
        ).use { db ->
            db.execSQL(
                "INSERT INTO entry_tags (entryId, kind, value, taggedAt, sourceHash) " +
                    "SELECT id, 'topic', 'Work', 1, 'h' FROM entries LIMIT 1",
            )
        }

        // Validates entry_tags, tracked_topics and topic_suggestions against 9.json.
        val db = helper.runMigrationsAndValidate(TOPICS9, 9, true, AppDatabase.MIGRATION_8_9)
        db.query("SELECT value, quote FROM entry_tags").use { c ->
            assertEquals(1, c.count)
            c.moveToFirst()
            assertEquals("Work", c.getString(0))
            assertTrue("old tags have no quote", c.isNull(1))
        }
        for (table in listOf("tracked_topics", "topic_suggestions")) {
            db.query("SELECT COUNT(*) FROM $table").use { c ->
                c.moveToFirst()
                assertEquals(table, 0, c.getInt(0))
            }
        }
        db.close()
    }

    @Test
    fun healthConnectWinsOnItsOwnDaysAndHandMarksStayElsewhere() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val body = BodyRepository(database.bodyDao(), { block -> block() }, now = { 1L })
        val markedOnly = LocalDate.of(2026, 11, 3)
        val both = LocalDate.of(2026, 11, 4)
        val fromHealthConnect = LocalDate.of(2026, 11, 5)
        try {
            runBlocking {
                body.editPeriodDays(mapOf(markedOnly to PeriodFlow.HEAVY, both to null))
                val replaced = body.replaceFromHealthConnect(
                    from = markedOnly,
                    to = fromHealthConnect,
                    health = emptyList(),
                    workouts = emptyList(),
                    periods = mapOf(
                        both to com.onedayonesecond.health.HcPeriodDay(PeriodFlow.LIGHT, "other-app"),
                        fromHealthConnect to com.onedayonesecond.health.HcPeriodDay(null, "other-app"),
                    ),
                )
                assertEquals(listOf(both), replaced)
                val days = body.allPeriodDays().associateBy { it.date }
                assertEquals(PeriodFlow.HEAVY, days.getValue(markedOnly).flow)
                assertTrue(days.getValue(markedOnly).markedHere)
                assertEquals(PeriodSource.HEALTH_CONNECT, days.getValue(both).source)
                assertEquals(PeriodFlow.LIGHT, days.getValue(both).flow)

                // Marking or unmarking here never changes a day another app wrote.
                val edit = body.editPeriodDays(mapOf(fromHealthConnect to PeriodFlow.HEAVY), remove = setOf(both, markedOnly))
                val after = body.allPeriodDays().associateBy { it.date }
                assertNull(after.getValue(fromHealthConnect).flow)
                assertEquals(PeriodSource.HEALTH_CONNECT, after.getValue(both).source)
                assertTrue(markedOnly !in after)

                body.undo(edit)
                assertTrue(markedOnly in body.allPeriodDays().map { it.date })

                assertEquals(listOf(markedOnly), body.deleteMarkedHere())
                assertEquals(setOf(both, fromHealthConnect), body.allPeriodDays().map { it.date }.toSet())
            }
        } finally {
            database.close()
        }
    }

    @Test
    fun deletingAnEntryDeletesItsTags() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            runBlocking {
                val id = database.journalDao().insertEntry(
                    Entry(date = entryDate, createdAt = 1, type = EntryType.WRITTEN, text = "Gym.", processing = ProcessingState.DONE),
                )
                database.tagDao().replaceTags(id, listOf(EntryTag(entryId = id, kind = EntryTag.KIND_HABIT, value = "Gym", taggedAt = 1, sourceHash = "h")))
                assertEquals(1, database.tagDao().allTags().size)
                database.tagDao().deleteEntry(id)
                assertTrue(database.tagDao().allTags().isEmpty())
                assertTrue(database.journalDao().allEntries().isEmpty())
            }
        } finally {
            database.close()
        }
    }

    private companion object {
        const val DB = "migration-test"
        const val OPENED = "migration-opened"
        const val FULL = "migration-full"
        const val TAGS = "migration-tags"
        const val BODY = "migration-body"
        const val BODY8 = "migration-body-8"
        const val TOPICS9 = "migration-topics-9"
    }
}
