package com.mangamanhwa.app.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import java.io.File
import java.io.RandomAccessFile

/**
 * Antes de que una versión nueva cambie la base de datos, se guarda una copia exacta del archivo en
 * la carpeta privada de la app (db-copias). La copia no se borra sola. Sirve para recuperar los datos
 * si una migración saliera mal (ver docs/auditoria-v1.0.37.md, «Recuperación»).
 *
 * M4.1 §11: la copia se hace al abrir la base de datos por primera vez ([OpenHelperFactory]), que Room hace
 * siempre fuera del hilo principal y justo antes de migrar; nada más la abre mientras tanto. Su resultado
 * distingue «no hacía falta», «hecha» y «fallida», y una copia solo vale si el registro (WAL) se volcó entero y
 * la copia pasa la comprobación de integridad.
 */
object PreMigrationCopy {
    const val FOLDER = "db-copias"

    /** Último fallo (se queda hasta que una copia posterior salga bien), para avisar en Ajustes › Copias. */
    private const val FAILURE_FILE = "ultimo-fallo.txt"

    sealed interface Outcome {
        /** Instalación nueva o base de datos ya al día: no había nada que copiar. */
        data object NotNeeded : Outcome
        data class Copied(val file: File) : Outcome
        /** No se pudo: la migración sigue protegida por su transacción, pero no queda copia previa. */
        data class Failed(val reason: String) : Outcome
    }

    /** Copia [name] si su versión es menor que [target]. No llamar en el hilo principal. */
    fun copy(context: Context, name: String, target: Int): Outcome {
        val file = context.getDatabasePath(name)
        if (!file.exists()) return Outcome.NotNeeded
        // Camino rápido sin abrir nada: la versión está en la cabecera del archivo. Solo sube, así que lo que
        // quede en el registro (-wal) nunca es una versión anterior.
        val header = headerVersion(file)
        if (header != null && header >= target) return Outcome.NotNeeded
        val dir = File(context.filesDir, FOLDER)
        var partial: File? = null
        val outcome = try {
            val version = SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE, KEEP_FILE).use { db ->
                // Lo pendiente en el registro pasa al archivo principal; si no pasa entero, la copia no valdría.
                db.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { c ->
                    if (c.moveToFirst() && c.getInt(0) != 0) error("el registro de la base de datos estaba ocupado")
                }
                db.version
            }
            if (version <= 0 || version >= target) {
                Outcome.NotNeeded
            } else {
                dir.mkdirs()
                val copy = File(dir, "${file.nameWithoutExtension}-v$version-${System.currentTimeMillis()}.db")
                partial = File(dir, copy.name + ".part").also { file.copyTo(it, overwrite = true) }
                check(partial.length() == file.length()) { "copia incompleta" }
                check(verify(partial, version)) { "la copia no pasó la comprobación de integridad" }
                check(partial.renameTo(copy)) { "no se pudo guardar la copia" }
                Outcome.Copied(copy)
            }
        } catch (e: Exception) {
            partial?.delete()
            Outcome.Failed(e.message ?: e.javaClass.simpleName)
        }
        val marker = File(dir, FAILURE_FILE)
        when (outcome) {
            is Outcome.Failed -> runCatching { dir.mkdirs(); marker.writeText("${System.currentTimeMillis()}\n${outcome.reason}") }
            is Outcome.Copied -> marker.delete()
            Outcome.NotNeeded -> Unit
        }
        return outcome
    }

    /** Quita el aviso del último fallo (lo pide el usuario desde Ajustes). */
    fun clearFailure(context: Context) {
        File(File(context.filesDir, FOLDER), FAILURE_FILE).delete()
    }

    /** El último fallo guardado: (cuándo, motivo), o null si no hay. */
    fun lastFailure(context: Context): Pair<Long, String>? = runCatching {
        val lines = File(File(context.filesDir, FOLDER), FAILURE_FILE).readLines()
        lines[0].toLong() to lines.drop(1).joinToString(" ")
    }.getOrNull()

    /** Copias guardadas, de la más reciente a la más antigua. */
    fun list(context: Context): List<File> =
        File(context.filesDir, FOLDER).listFiles { f -> f.name.endsWith(".db") }.orEmpty().sortedByDescending { it.lastModified() }

    /**
     * Si SQLite ve el archivo dañado, el gestor de errores de serie de Android lo BORRA. Aquí no se borra nada:
     * el original se queda como está (Room decidirá) y la copia dañada la quita [copy].
     */
    private val KEEP_FILE = android.database.DatabaseErrorHandler { }

    /** `user_version` de la cabecera de SQLite (bytes 60–63), sin abrir la base de datos. */
    private fun headerVersion(file: File): Int? = runCatching {
        RandomAccessFile(file, "r").use { f ->
            if (f.length() < 100) return null
            f.seek(60)
            f.readInt()
        }
    }.getOrNull()

    /** La copia se abre (solo lectura), tiene la versión esperada y pasa `quick_check`. */
    private fun verify(copy: File, version: Int): Boolean =
        SQLiteDatabase.openDatabase(copy.path, null, SQLiteDatabase.OPEN_READONLY, KEEP_FILE).use { db ->
            db.version == version && db.rawQuery("PRAGMA quick_check", null).use { it.moveToFirst() && it.getString(0) == "ok" }
        }

    /**
     * Hace la copia justo antes de que Room abra (y migre) la base de datos, en el hilo de la primera consulta.
     * [onResult] recibe el resultado una sola vez.
     */
    class OpenHelperFactory(
        private val context: Context,
        private val target: Int,
        private val onResult: (Outcome) -> Unit = {},
        private val delegate: SupportSQLiteOpenHelper.Factory = FrameworkSQLiteOpenHelperFactory(),
    ) : SupportSQLiteOpenHelper.Factory {
        override fun create(configuration: SupportSQLiteOpenHelper.Configuration): SupportSQLiteOpenHelper {
            val helper = delegate.create(configuration)
            val name = configuration.name ?: return helper // en memoria: no hay archivo
            return object : SupportSQLiteOpenHelper by helper {
                @Volatile private var done = false

                private fun ensureCopied() {
                    if (done) return
                    synchronized(this) {
                        if (!done) {
                            onResult(copy(context, name, target))
                            done = true
                        }
                    }
                }

                override val writableDatabase: SupportSQLiteDatabase
                    get() = ensureCopied().let { helper.writableDatabase }
                override val readableDatabase: SupportSQLiteDatabase
                    get() = ensureCopied().let { helper.readableDatabase }
            }
        }
    }
}
