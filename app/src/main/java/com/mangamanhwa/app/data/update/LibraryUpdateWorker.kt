package com.mangamanhwa.app.data.update

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.mangamanhwa.app.appContainer
import java.util.concurrent.TimeUnit

/**
 * Revisión periódica de la biblioteca (una sola tarea para todas las obras). Se despierta cada hora,
 * pero solo revisa las obras a las que les toca (M1.1 §21): el día previsto cada 1, 3 o 6 horas (Ajustes),
 * los demás días cada 6, en hiatus o terminadas sin saber si falta traducción una vez al día, y las que
 * el Calendario no sigue solo si tienen descarga automática (una vez al día). Android decide la hora
 * exacta: no se prometen comprobaciones a una hora concreta. Lo detectado se apunta en el registro de
 * publicaciones y se avisa desde ahí ([PublicationNotifier]), igual que lo que detecten la revisión
 * manual o la ficha: así ningún capítulo se queda sin avisar porque otra vía lo viera antes.
 */
class LibraryUpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val container = applicationContext.appContainer
        val repository = container.repository
        // Lo que quedó pendiente (la app se cerró antes de avisar) se avisa primero.
        runCatching { deliver(applicationContext) }
        // Si cambió la zona horaria, los días previstos se recalculan con el historial (sin peticiones).
        runCatching { repository.tracking.recomputeIfZoneChanged() }
        runCatching { repository.recoverPreviousSchedules(com.mangamanhwa.app.data.local.PreMigrationCopy.list(applicationContext)) }
        runCatching { repository.checkDue(via = PublicationLog.VIA_PERIODIC) }.getOrElse { return Result.retry() }
        runCatching { deliver(applicationContext) }
        // Catálogos públicos caducados de las obras que se siguen (pocas por vuelta, espaciadas).
        runCatching { repository.refreshCatalogs(repository.followedIds(), max = CATALOGS_PER_RUN) }
        // M8: cambios de estado editorial confirmados (regresos, temporadas, finales) con lo ya guardado.
        runCatching { repository.tracking.observeEditorial(repository.libraryEntries()) }
        // M8 §2.5: obras sin fuente (si lo activaste): como mucho una por vuelta; se propone, nunca se cambia.
        if (container.settings.current().notices.trackUnsourced) runCatching { container.malSync.suggestSourceForOne() }
        runCatching { deliver(applicationContext) }
        // Descargas automáticas: lo pausado por espacio y las obras que no están en la biblioteca (las de la
        // biblioteca ya se pusieron en cola al revisarlas, con o sin notificaciones).
        runCatching { container.autoDownloads.reconcileOutsideLibrary() }
        // Aprovecha la misma revisión (ya con internet) para sincronizar con MyAnimeList.
        if (container.malSync.autoSync) container.malSync.syncIfDue(maxAgeMs = 5 * 60 * 60 * 1000L)
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "library-updates"

        /** Cada cuánto se despierta (lo que revisa en cada vuelta lo decide el seguimiento). */
        const val PERIOD_HOURS = 1L

        /** Obras cuyo catálogo se actualiza como mucho en cada vuelta. */
        const val CATALOGS_PER_RUN = 5

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<LibraryUpdateWorker>(PERIOD_HOURS, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            // UPDATE: quien venía de la versión anterior (cada 6 horas) pasa a despertarse cada hora sin
            // perder la tarea ni empezar de cero.
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
        }

        /**
         * Avisa de lo pendiente con las preferencias de ahora (M8: un solo repartidor para capítulos, cambios
         * editoriales, fuentes y recordatorios) y deja programada la próxima entrega con hora, si hace falta.
         */
        suspend fun deliver(context: Context, reminders: Boolean = false): Int {
            val container = context.appContainer
            val repository = container.repository
            val prefs = container.settings.current().notices
            if (reminders) runCatching { com.mangamanhwa.app.data.notices.NoticeWorker.addReminders(context, prefs) }
            // Se calcula solo si hay algo que repartir, y una vez para todas las obras.
            var infos: Map<String, PublicationNotifier.WorkInfo>? = null
            val posted = PublicationNotifier.deliver(context, repository.publications, repository.notices, prefs, info = { id ->
                (infos ?: repository.noticeInfos().also { infos = it })[id]
            })
            runCatching { repository.notices.prune(prefs.retentionDays, System.currentTimeMillis()) }
            runCatching {
                com.mangamanhwa.app.data.notices.NoticeWorker.schedule(context, prefs, repository.publications.database.noticeDao().waitingCount() > 0)
            }
            return posted
        }
    }
}
