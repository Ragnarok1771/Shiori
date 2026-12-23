package com.mangamanhwa.app.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.mangamanhwa.app.data.SettingsRepository
import com.mangamanhwa.app.data.notices.NoticeKind
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * M8.1 §1.10: cambiar los avisos en Ajustes › Calendario y avisos (la pantalla de verdad) reprograma ya el único
 * temporizador de avisos: encender los recordatorios lo programa para su hora y apagarlos (sin nada esperando) lo quita.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NoticeRescheduleM81Test {
    @get:Rule val rule = createComposeRule()
    private val context = RuntimeEnvironment.getApplication()

    private fun timer(): WorkInfo? = WorkManager.getInstance(context).getWorkInfosForUniqueWork("notices-timer").get().lastOrNull()

    @Test fun changingSettingsReschedulesTheTimer() {
        // Otras pruebas de la misma batería dejan WorkManager iniciado con ejecutores que no hacen nada (y las consultas
        // no volverían nunca): aquí se empieza de cero con uno que sí trabaja.
        listOf("sDelegatedInstance", "sDefaultInstance").forEach { name ->
            androidx.work.impl.WorkManagerImpl::class.java.getDeclaredField(name).apply { isAccessible = true }.set(null, null)
        }
        WorkManager.initialize(context, Configuration.Builder().setExecutor(java.util.concurrent.Executors.newSingleThreadExecutor()).build())
        val repo = SettingsRepository(context)
        rule.setContent {
            val settings by repo.settings.collectAsState(initial = null)
            settings?.let { Column(Modifier.verticalScroll(rememberScrollState())) { NoticeSettings(it, repo) } }
        }
        rule.waitForIdle()
        // De serie: sin recordatorios y nada esperando, no hay temporizador.
        assertTrue(timer()?.state != WorkInfo.State.ENQUEUED)
        runBlocking {
            repo.setNoticeKind(NoticeKind.GOAL, true)
            repo.setNoticeReminders(com.mangamanhwa.app.data.notices.ReminderFrequency.entries.first(), 23 * 60 + 59)
        }
        rule.waitUntil(10_000) { timer()?.state == WorkInfo.State.ENQUEUED }
        // Programado para la hora del recordatorio (en las próximas 24 h), no al momento.
        val delay = timer()!!.initialDelayMillis
        assertTrue("$delay", delay in 1..24 * 60 * 60_000L)
        runBlocking { repo.setNoticeKind(NoticeKind.GOAL, false) }
        rule.waitUntil(10_000) { timer()?.state == WorkInfo.State.CANCELLED }
        assertEquals(WorkInfo.State.CANCELLED, timer()!!.state)
    }
}
