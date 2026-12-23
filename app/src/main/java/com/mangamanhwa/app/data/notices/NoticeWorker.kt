package com.mangamanhwa.app.data.notices

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.mangamanhwa.app.appContainer
import com.mangamanhwa.app.data.update.LibraryUpdateWorker
import kotlinx.coroutines.flow.first
import androidx.core.content.edit
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/**
 * M8 §2.8–2.9: la única tarea con hora de los avisos (sin internet ni consultas a servicios): al acabar las horas de
 * silencio o a la hora del resumen diario entrega lo que esperaba, y a la hora elegida apunta los recordatorios de
 * objetivos. Se programa una sola vez para el próximo momento que haga falta (no una por obra ni por aviso). Android
 * puede retrasarla: no se promete la hora exacta.
 */
class NoticeWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        runCatching { LibraryUpdateWorker.deliver(applicationContext, reminders = true) }
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "notices-timer"

        /** Apunta los recordatorios que tocan ahora (no hace nada si están desactivados o aún no es la hora). */
        suspend fun addReminders(context: Context, prefs: NoticePrefs, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()) {
            if (NoticeKind.GOAL !in prefs.kinds || NoticePolicy.minuteOf(now, zone) < prefs.reminderMinute) return
            val repository = context.appContainer.repository
            val goals = repository.observeGoals().first()
            if (goals.none { it.state == com.mangamanhwa.app.data.stats.GoalState.ACTIVE.name }) return
            val activity = com.mangamanhwa.app.data.stats.ActivityIndex(repository.observeActivity().first(), zone).daily
            val due = unsent(context, NoticeCenter.reminders(goals, activity, prefs, now, zone))
            repository.notices.add(due)
            markSent(context, due, Instant.ofEpochMilli(now).atZone(zone).toLocalDate())
        }

        private fun sent(context: Context) = context.getSharedPreferences("notice_reminders", Context.MODE_PRIVATE)

        /**
         * Los recordatorios que aún no se apuntaron en su periodo. Se recuerda aparte del historial: borrar uno del
         * historial no hace que vuelva a salir el mismo día.
         */
        fun unsent(context: Context, items: List<NoticeEntity>): List<NoticeEntity> {
            val done = done(context)
            return items.filter { it.id !in done }
        }

        /** Apunta [items] como ya recordados y olvida lo de hace más de 8 días (el id acaba en la fecha). */
        fun markSent(context: Context, items: List<NoticeEntity>, today: LocalDate) {
            if (items.isEmpty()) return
            val cutoff = today.minusDays(8).toString()
            val keep = (done(context) + items.map { it.id }).filter { it.substringAfterLast('|') >= cutoff }.toSet()
            sent(context).edit { putStringSet("done", keep) }
        }

        private fun done(context: Context): Set<String> = sent(context).getStringSet("done", null).orEmpty()

        /** Programa (o quita) la próxima vuelta según lo que espera y los recordatorios. */
        fun schedule(context: Context, prefs: NoticePrefs, hasWaiting: Boolean, now: Long = System.currentTimeMillis()) {
            val manager = WorkManager.getInstance(context)
            val at = NoticePolicy.nextWake(prefs, now, ZoneId.systemDefault(), hasWaiting, reminders = NoticeKind.GOAL in prefs.kinds)
            if (at == null) {
                manager.cancelUniqueWork(WORK_NAME)
                return
            }
            val request = OneTimeWorkRequestBuilder<NoticeWorker>().setInitialDelay((at - now).coerceAtLeast(0), TimeUnit.MILLISECONDS).build()
            manager.enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.REPLACE, request)
        }
    }
}
