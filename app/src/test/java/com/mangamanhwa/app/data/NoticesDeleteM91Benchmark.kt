package com.mangamanhwa.app.data

import androidx.room.Room
import com.mangamanhwa.app.data.local.AppDatabase
import com.mangamanhwa.app.data.notices.Delivery
import com.mangamanhwa.app.data.notices.NoticeCenter
import com.mangamanhwa.app.data.notices.NoticeEntity
import com.mangamanhwa.app.data.notices.NoticeKind
import com.mangamanhwa.app.data.update.PublicationEventEntity
import com.mangamanhwa.app.data.update.PublicationLog
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File

/**
 * M9.1 §2.1: cuánto tarda el borrado definitivo con el historial lleno (5.000 avisos, el máximo que se guarda) y la
 * reparación que hace cada pasada del repartidor. Solo bajo demanda (-Dperf=<archivo.md>). Datos inventados; JVM +
 * Robolectric, no un teléfono: sirve para comparar, no para prometer tiempos.
 */
@RunWith(RobolectricTestRunner::class)
class NoticesDeleteM91Benchmark {
    private val context = RuntimeEnvironment.getApplication()

    private fun fill(db: AppDatabase, works: Int, perWork: Int) = runBlocking {
        val notices = ArrayList<NoticeEntity>()
        val events = ArrayList<PublicationEventEntity>()
        for (w in 0 until works) for (c in 1..perWork) {
            val workId = "w:b$w"
            notices += NoticeEntity("N|$w|$c", NoticeKind.CHAPTERS.name, workId, "Obra $w", "Capítulo $c nuevo", chapters = "$c", createdAt = c.toLong(), delivery = Delivery.POSTED.name)
            events += PublicationEventEntity("$workId|$c", workId, "Obra $w", "$c", c.toDouble(), null, 1L, PublicationLog.VIA_PERIODIC, PublicationLog.DELIVERED, 2L)
        }
        notices.chunked(500).forEach { db.noticeDao().insert(it) }
        db.publicationEventDao().upsertAll(events)
    }

    private fun ms(block: suspend () -> Unit): Double = runBlocking { val t = System.nanoTime(); block(); (System.nanoTime() - t) / 1e6 }

    @Test fun measure() {
        val out = System.getProperty("perf")
        assumeTrue("Solo bajo demanda (-Dperf=<archivo.md>)", !out.isNullOrBlank())
        val sb = StringBuilder("| Caso | ms |\n|---|---:|\n")
        repeat(2) { round ->
            val rows = listOf(
                "Borrar 1 aviso (5.000 en el historial, 2.500 obras)" to { db: AppDatabase -> ms { NoticeCenter(db).delete(listOf("N|7|1")) } },
                "Borrar todo el historial (5.000 avisos, 2.500 obras)" to { db: AppDatabase -> ms { NoticeCenter(db).deleteWhere(null, unread = false) } },
                "Reparación de una pasada (5.000 avisados con su aviso)" to { db: AppDatabase -> ms { NoticeCenter(db).repairOrphans() } },
            )
            for ((name, run) in rows) {
                val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
                fill(db, works = 2_500, perWork = 2)
                val t = run(db)
                if (round == 1) sb.append("| $name | ${"%.1f".format(java.util.Locale.ROOT, t)} |\n")
                db.close()
            }
        }
        File(out).apply { parentFile?.mkdirs() }.writeText(sb.toString())
        println(sb)
    }
}
