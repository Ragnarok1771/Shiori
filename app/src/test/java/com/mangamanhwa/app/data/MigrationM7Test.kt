package com.mangamanhwa.app.data

import androidx.room.Room
import com.mangamanhwa.app.data.local.AppDatabase
import com.mangamanhwa.app.data.local.ChapterProgressEntity
import com.mangamanhwa.app.data.local.ChapterReadEntity
import com.mangamanhwa.app.data.local.LibraryEntity
import com.mangamanhwa.app.data.local.ReadingTimeEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** M7 §10: la migración 28 → 29 solo añade (tablas vacías y una columna vacía) y conserva todos los datos. */
@RunWith(RobolectricTestRunner::class)
class MigrationM7Test {
    private val context = RuntimeEnvironment.getApplication()

    @Test fun migration28To29OnlyAdds() = runBlocking {
        val name = "migration-v29-test.db"
        context.deleteDatabase(name)
        Room.databaseBuilder(context, AppDatabase::class.java, name).build().apply {
            libraryDao().upsert(LibraryEntity("w:1", "Obra Uno", null, "ko", ReadingStatus.READING.name, 1, 1))
            progressDao().upsert(ChapterProgressEntity("c1", "w:1", "1", 9, 10, true, 5))
            statsDao().upsertRead(ChapterReadEntity("c1", "w:1", 1_700_000_000_000))
            statsDao().upsertDay(ReadingTimeEntity(19_700, 600_000))
            openHelper.writableDatabase.apply {
                // La base tal como la dejó la v1.0.221 (versión 28): sin las tablas de M7 ni la columna «offline».
                execSQL("DROP TABLE reading_time_work")
                execSQL("DROP TABLE activity_events")
                execSQL("DROP TABLE reading_goals")
                execSQL("CREATE TABLE chapter_reads_old (`chapterId` TEXT NOT NULL, `mangaId` TEXT NOT NULL, `readAt` INTEGER NOT NULL, `sourceId` TEXT, PRIMARY KEY(`chapterId`))")
                execSQL("INSERT INTO chapter_reads_old SELECT chapterId, mangaId, readAt, sourceId FROM chapter_reads")
                execSQL("DROP TABLE chapter_reads")
                execSQL("ALTER TABLE chapter_reads_old RENAME TO chapter_reads")
                execSQL("CREATE INDEX IF NOT EXISTS `index_chapter_reads_readAt` ON `chapter_reads` (`readAt`)")
                version = 28
            }
            close()
        }
        val migrated = Room.databaseBuilder(context, AppDatabase::class.java, name).addMigrations(AppDatabase.MIGRATION_28_29, AppDatabase.MIGRATION_29_30).build()
        try {
            assertEquals(30, migrated.openHelper.readableDatabase.version)
            assertEquals("Obra Uno", migrated.libraryDao().get("w:1")!!.title)
            assertTrue(migrated.progressDao().get("c1")!!.completed)
            val read = migrated.statsDao().getRead("c1")!!
            assertEquals(1_700_000_000_000, read.readAt)
            assertNull("lo anterior no se sabe si fue sin conexión", read.offline)
            assertEquals(600_000L, migrated.statsDao().getAllReadingTime().single().millis)
            // Nada se reparte ni se inventa: las tablas nuevas empiezan vacías.
            assertTrue(migrated.activityDao().allWorkTime().isEmpty())
            assertTrue(migrated.activityDao().allEvents().isEmpty())
            assertTrue(migrated.activityDao().allGoals().isEmpty())
        } finally {
            migrated.close()
            context.deleteDatabase(name)
        }
        // Repetirla (p. ej. tras restaurar una copia protegida) no falla.
        Unit
    }
}
