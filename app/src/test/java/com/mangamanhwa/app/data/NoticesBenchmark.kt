package com.mangamanhwa.app.data

import android.Manifest
import androidx.room.Room
import androidx.room.withTransaction
import com.mangamanhwa.app.data.calendar.TrackingPrefs
import com.mangamanhwa.app.data.calendar.WorkTrackingEntity
import com.mangamanhwa.app.data.extensions.ExtensionCatalog
import com.mangamanhwa.app.data.extensions.ExtensionManager
import com.mangamanhwa.app.data.extensions.ExtensionRepoClient
import com.mangamanhwa.app.data.local.AppDatabase
import com.mangamanhwa.app.data.local.LibraryEntity
import com.mangamanhwa.app.data.remote.MangaDexApi
import com.mangamanhwa.app.data.update.PublicationLog
import com.mangamanhwa.app.data.update.PublicationNotifier
import com.mangamanhwa.app.ui.calendar.CalendarViewModel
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
import org.robolectric.Shadows.shadowOf
import java.io.File
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicInteger

/**
 * M8 §3.30 — Calendario y avisos con 200, 2.000 y 10.000 obras (datos ficticios, sin red). Solo bajo demanda:
 * `./gradlew :app:testDebugUnitTest --tests '*NoticesBenchmark' -Dperf=<archivo.md>`. Usa solo funciones que ya
 * existían en la v1.0.223, para poder ejecutar el mismo archivo sobre aquella versión y comparar (la pasada editorial,
 * nueva de M8, se mide en `NoticesEditorialBenchmark`). Mide en el ordenador (JVM + Robolectric), no en un teléfono.
 *
 * - Calendario: cálculo completo de la pantalla (seguimiento de todas las obras + días + «Otros»).
 * - Entrega: 20 obras con un capítulo nuevo cada una, repartidas en Android (lo que hace cada revisión).
 */
@RunWith(RobolectricTestRunner::class)
class NoticesBenchmark {
    private val context = RuntimeEnvironment.getApplication()

    @Test fun measure() = runBlocking {
        val out = System.getProperty("perf")
        assumeTrue(out != null)
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val lines = ArrayList<String>()
        lines += "| Obras | Calendario (ms) | Consultas del Calendario | Entrega de 20 avisos (ms) | Consultas de la entrega |"
        lines += "|---:|---:|---:|---:|---:|"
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
            val statuses = listOf("ongoing", "hiatus", "completed", "ongoing", "cancelled")
            db.withTransaction {
                (0 until size).forEach {
                    db.libraryDao().upsert(LibraryEntity("md-$it", "Obra ficticia $it", null, "ko", ReadingStatus.READING.name, now, now, latestChapter = 10.0, sourceId = "md-$it"))
                }
            }
            db.trackingDao().upsert(
                (0 until size).map {
                    WorkTrackingEntity(
                        workId = "md-$it", sourceStatus = statuses[it % statuses.size], sourceOrigin = "MANGADEX", sourceStatusAt = now,
                        frequency = if (it % 3 == 0) "IRREGULAR" else "WEEKLY", days = 1 shl (it % 7), confidence = "HIGH",
                        scheduleOrigin = "SOURCE", samples = 8, lastRelease = now - 3 * 86_400_000L, computedAt = now,
                    )
                },
            )
            val library = db.libraryDao().getAll()
            val today = LocalDate.now()
            // Una pasada de calentamiento (JIT) antes de medir.
            CalendarViewModel.build(repository.tracking.tracked(library, today), TrackingPrefs(), today)
            queries.set(0)
            var started = System.nanoTime()
            CalendarViewModel.build(repository.tracking.tracked(library, today), TrackingPrefs(), today)
            val calendarMs = (System.nanoTime() - started) / 1_000_000
            val calendarQueries = queries.get()
            (0 until 20).forEach { i ->
                val id = "md-${i * (size / 20)}"
                repository.publications.record(id, "Obra ficticia", listOf(Chapter("$id-11", id, "11", null, null, "es", emptyList(), 20, null)), 10.0, PublicationLog.VIA_PERIODIC)
            }
            queries.set(0)
            started = System.nanoTime()
            val delivered = PublicationNotifier.deliverPending(context, repository.publications, true)
            val deliverMs = (System.nanoTime() - started) / 1_000_000
            check(delivered == 20) { "se esperaban 20 obras avisadas, salieron $delivered" }
            lines += "| ${"%,d".format(size).replace(',', '.')} | $calendarMs | $calendarQueries | $deliverMs | ${queries.get()} |"
            db.close()
        }
        File(out!!).appendText("\n## NoticesBenchmark\n\n" + lines.joinToString("\n") + "\n")
    }
}
