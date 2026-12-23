package com.mangamanhwa.app.data

import androidx.room.Room
import androidx.room.withTransaction
import com.mangamanhwa.app.data.calendar.WorkTrackingEntity
import com.mangamanhwa.app.data.extensions.ExtensionCatalog
import com.mangamanhwa.app.data.extensions.ExtensionManager
import com.mangamanhwa.app.data.extensions.ExtensionRepoClient
import com.mangamanhwa.app.data.local.AppDatabase
import com.mangamanhwa.app.data.local.LibraryEntity
import com.mangamanhwa.app.data.remote.MangaDexApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

/**
 * M8 §3.30 — La pasada editorial (nueva en M8: compara el estado de cada obra con el último observado) con 200,
 * 2.000 y 10.000 obras. Solo bajo demanda (`-Dperf=<archivo.md>`). Datos ficticios, sin red, en el ordenador.
 * Primera pasada: apunta el estado de todas (sin avisos). Segunda: nada cambió. Tercera: cambia el 1 % (avisos).
 */
@RunWith(RobolectricTestRunner::class)
class NoticesEditorialBenchmark {
    private val context = RuntimeEnvironment.getApplication()

    @Test fun measure() = runBlocking {
        val out = System.getProperty("perf")
        assumeTrue(out != null)
        val lines = ArrayList<String>()
        lines += "| Obras | 1.ª pasada (ms / consultas) | Sin cambios (ms / consultas) | 1 % cambia (ms / consultas / avisos) |"
        lines += "|---:|---:|---:|---:|"
        for (size in listOf(200, 2_000, 10_000)) {
            val queries = AtomicInteger()
            val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
                .setQueryCallback({ _, _ -> queries.incrementAndGet() }) { it.run() }
                .allowMainThreadQueries().build()
            val offline = OkHttpClient.Builder().addInterceptor { throw java.net.UnknownHostException("sin red") }.build()
            val manager = ExtensionManager(context, ExtensionRepoClient(offline, Json), offline).also { it.start() }
            withTimeout(20_000) { manager.ready.first { it } }
            val repository = MangaRepository(MangaDexApi(offline, Json), db, ExtensionCatalog(manager))
            val now = System.currentTimeMillis()
            db.withTransaction {
                (0 until size).forEach {
                    db.libraryDao().upsert(LibraryEntity("md-$it", "Obra ficticia $it", null, "ko", ReadingStatus.READING.name, now, now, sourceId = "md-$it"))
                }
            }
            db.trackingDao().upsert((0 until size).map { WorkTrackingEntity("md-$it", sourceStatus = "hiatus", sourceOrigin = "MANGADEX", sourceStatusAt = now) })
            val library = repository.libraryEntries()
            fun pass(): Triple<Long, Int, Int> = runBlocking {
                queries.set(0)
                val started = System.nanoTime()
                val n = repository.tracking.observeEditorial(library)
                Triple((System.nanoTime() - started) / 1_000_000, queries.get(), n)
            }
            val first = pass()
            check(first.third == 0)
            val same = pass()
            check(same.third == 0)
            val changed = (0 until size step 100).map { "md-$it" }
            db.trackingDao().upsert(changed.map { db.trackingDao().get(it)!!.copy(sourceStatus = "ongoing") })
            val third = pass()
            check(third.third == changed.size) { "avisos ${third.third} != ${changed.size}" }
            lines += "| ${"%,d".format(size).replace(',', '.')} | ${first.first} / ${first.second} | ${same.first} / ${same.second} | ${third.first} / ${third.second} / ${third.third} |"
            db.close()
        }
        File(out!!).appendText("\n## NoticesEditorialBenchmark\n\n" + lines.joinToString("\n") + "\n")
    }
}
