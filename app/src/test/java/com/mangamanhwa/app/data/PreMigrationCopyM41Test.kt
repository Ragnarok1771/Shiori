package com.mangamanhwa.app.data

import android.database.sqlite.SQLiteDatabase
import android.os.Looper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import com.mangamanhwa.app.data.local.PreMigrationCopy
import com.mangamanhwa.app.data.local.PreMigrationCopy.Outcome
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.io.RandomAccessFile

/**
 * M4.1 §11 (prueba 30 de §13): copia previa a la migración. Distingue «no hacía falta», «hecha» y «fallida»; vuelca
 * el registro (WAL) antes de copiar; una copia dañada o incompleta no vale y no deja restos; y se hace al abrir la
 * base de datos, fuera del hilo principal y antes de migrar. Bases de datos inventadas.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PreMigrationCopyM41Test {
    private val context = RuntimeEnvironment.getApplication()
    private val folder get() = File(context.filesDir, PreMigrationCopy.FOLDER)

    @Before fun setUp() { folder.deleteRecursively() }
    @After fun tearDown() { folder.deleteRecursively() }

    private fun dbFile(name: String) = context.getDatabasePath(name).apply {
        parentFile?.mkdirs()
        delete()
        File("$path-wal").delete()
        File("$path-shm").delete()
    }

    /** Una base de datos de versión [version] con [rows] filas (varias páginas). */
    private fun create(name: String, version: Int, rows: Int = 300): File {
        val file = dbFile(name)
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL("CREATE TABLE obras (id INTEGER PRIMARY KEY, titulo TEXT NOT NULL)")
            db.beginTransaction()
            repeat(rows) { db.execSQL("INSERT INTO obras (titulo) VALUES (?)", arrayOf("Obra de ejemplo número $it con un título largo")) }
            db.setTransactionSuccessful()
            db.endTransaction()
            db.version = version
        }
        return file
    }

    private fun count(file: File) = SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
        db.rawQuery("SELECT COUNT(*) FROM obras", null).use { it.moveToFirst(); it.getInt(0) }
    }

    @Test fun t30a_notNeededCopiedAndFailedAreDifferent() {
        // Sin base de datos o ya al día: no hacía falta (y no es un fallo).
        assertEquals(Outcome.NotNeeded, PreMigrationCopy.copy(context, "no-existe.db", 27))
        create("al-dia.db", version = 27)
        assertEquals(Outcome.NotNeeded, PreMigrationCopy.copy(context, "al-dia.db", 27))
        assertNull(PreMigrationCopy.lastFailure(context))

        // Dañada: la copia no pasa la comprobación de integridad → fallida, sin restos ni copia «válida».
        val broken = create("danada.db", version = 26)
        // Todo al archivo principal (sin registro) y se estropea una página de datos.
        val page = SQLiteDatabase.openDatabase(broken.path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
            db.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { it.moveToFirst() }
            db.rawQuery("PRAGMA page_size", null).use { it.moveToFirst(); it.getLong(0) }
        }
        assertTrue(broken.length() > page * 4)
        RandomAccessFile(broken, "rw").use { f ->
            f.seek(page * 2)
            f.write(ByteArray(page.toInt()) { 0x5A })
        }
        val failed = PreMigrationCopy.copy(context, "danada.db", 27)
        assertTrue("fallida: $failed", failed is Outcome.Failed)
        assertTrue(PreMigrationCopy.list(context).isEmpty())
        assertFalse("sin copias a medias", folder.listFiles().orEmpty().any { it.name.endsWith(".part") })
        assertNotNull("se avisa en Ajustes", PreMigrationCopy.lastFailure(context))
        assertTrue("el original no se toca", broken.exists())

        // Una copia buena después quita el aviso.
        create("buena.db", version = 26)
        val ok = PreMigrationCopy.copy(context, "buena.db", 27)
        assertTrue(ok is Outcome.Copied)
        assertEquals(300, count((ok as Outcome.Copied).file))
        assertNull(PreMigrationCopy.lastFailure(context))
    }

    @Test fun t30b_pendingWalIsInTheCopy() {
        val file = create("registro.db", version = 26, rows = 10)
        // Otra conexión deja 50 filas en el registro (WAL) sin volcar al archivo principal.
        val writer = SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE)
        try {
            writer.enableWriteAheadLogging()
            writer.rawQuery("PRAGMA wal_autocheckpoint=0", null).use { it.moveToFirst() }
            repeat(50) { writer.execSQL("INSERT INTO obras (titulo) VALUES ('Nueva $it')") }
            assertTrue("hay registro pendiente", File(file.path + "-wal").length() > 0)
            val copy = PreMigrationCopy.copy(context, "registro.db", 27)
            assertTrue("$copy", copy is Outcome.Copied)
            assertEquals(60, count((copy as Outcome.Copied).file))
        } finally {
            writer.close()
        }
    }

    @Test fun t30c_copyHappensWhenOpeningOffTheMainThreadAndBeforeMigrating() {
        create("app.db", version = 26)
        val results = mutableListOf<Pair<Outcome, Boolean>>()
        var copiesAtMigration = -1
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name("app.db")
            .callback(object : SupportSQLiteOpenHelper.Callback(27) {
                override fun onCreate(db: SupportSQLiteDatabase) = Unit
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                    copiesAtMigration = PreMigrationCopy.list(context).size
                    db.execSQL("ALTER TABLE obras ADD COLUMN nota REAL")
                }
            })
            .build()
        val helper = PreMigrationCopy.OpenHelperFactory(context, 27, onResult = { results += it to (Looper.myLooper() == Looper.getMainLooper()) })
            .create(config)
        // Crear el ayudante no abre ni copia nada (lo que hace la app al arrancar, en el hilo principal).
        assertTrue(results.isEmpty())
        val worker = Thread { helper.writableDatabase; helper.readableDatabase }.apply { start(); join() }
        assertFalse(worker.isAlive)
        assertEquals(1, results.size)
        assertTrue(results[0].first is Outcome.Copied)
        assertFalse("fuera del hilo principal", results[0].second)
        assertEquals("la copia ya existía al migrar", 1, copiesAtMigration)
        SQLiteDatabase.openDatabase((results[0].first as Outcome.Copied).file.path, null, SQLiteDatabase.OPEN_READONLY).use { assertEquals(26, it.version) }
        assertEquals(27, helper.writableDatabase.version)
        helper.close()
    }
}
