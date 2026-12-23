package com.mangamanhwa.app.ui.settings

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mangamanhwa.app.appContainer
import com.mangamanhwa.app.data.Settings
import com.mangamanhwa.app.data.SettingsRepository
import com.mangamanhwa.app.data.notices.DeliveryMode
import com.mangamanhwa.app.data.notices.NoticeKind
import com.mangamanhwa.app.data.notices.NoticePolicy
import com.mangamanhwa.app.data.notices.NoticePrefs
import com.mangamanhwa.app.data.notices.ReminderFrequency
import com.mangamanhwa.app.data.notices.WorkNoticeMode
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** Para qué sirve cada tipo (M8 §2.7). */
private val KIND_HELP = mapOf(
    NoticeKind.CHAPTERS to "Capítulos que de verdad han salido en tu fuente (una fecha prevista nunca avisa sola).",
    NoticeKind.TRANSLATION to "Capítulos que faltaban por traducir o en medio de la lista, y la traducción completa.",
    NoticeKind.RETURN to "Una obra en pausa o hiatus vuelve a publicarse (lo confirma un catálogo).",
    NoticeKind.SEASON to "Empieza una temporada nueva tras un descanso entre temporadas.",
    NoticeKind.ENDED to "Un catálogo confirma que la obra terminó o se canceló (la sigues teniendo en la Biblioteca).",
    NoticeKind.SCHEDULE to "La obra cambia de día o de ritmo de forma fiable. Puede avisar a menudo: apagado de serie.",
    NoticeKind.SOURCE to "Se encontró dónde leer una obra «Sin fuente» (activa también la búsqueda de abajo).",
    NoticeKind.GOAL to "Un recordatorio neutro de tus objetivos activos sin cumplir. Apagado de serie.",
)

private fun hhmm(minute: Int) = "%02d:%02d".format(minute / 60, minute % 60)

/**
 * M8 §2.7–2.9: los avisos en Ajustes › Calendario y avisos. Todo se apunta siempre en el centro de avisos (la campana
 * del Calendario); esto decide qué sale en Android y cuándo. No cambia los ajustes generales del teléfono.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NoticeSettings(settings: Settings, repo: SettingsRepository) {
    val scope = rememberCoroutineScope()
    val n = settings.notices
    val context = LocalContext.current
    // Cambiar el silencio, el resumen o los recordatorios reprograma el temporizador ya (también sin conexión).
    LaunchedEffect(n) {
        runCatching {
            val waiting = context.appContainer.repository.publications.database.noticeDao().waitingCount() > 0
            com.mangamanhwa.app.data.notices.NoticeWorker.schedule(context, n, waiting)
        }
    }
    var timeFor by remember { mutableStateOf<String?>(null) }
    Section("Tipos de aviso")
    Text(
        "Todos quedan en el historial (campana del Calendario); aquí eliges cuáles salen en Android.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp),
    )
    NoticeKind.entries.forEach { kind ->
        SwitchRow(kind.label, KIND_HELP.getValue(kind), kind in n.kinds) { on -> scope.launch { repo.setNoticeKind(kind, on) } }
    }
    Section("Cómo llegan")
    DeliveryMode.entries.forEach { mode ->
        RadioRow(mode.label, mode.detail, n.mode == mode) { scope.launch { repo.setNoticeMode(mode) } }
    }
    if (n.mode == DeliveryMode.DAILY) ActionRow("Hora del resumen", hhmm(n.digestMinute)) { timeFor = "digest" }
    Section("Horas de silencio")
    SwitchRow(
        "Silenciar por la noche",
        "Durante esas horas se sigue comprobando y descargando, pero los avisos esperan y salen juntos al terminar. " +
            "Puede cruzar la medianoche. Los recordatorios que caen dentro no salen.",
        n.quiet,
    ) { scope.launch { repo.setNoticeQuiet(it) } }
    if (n.quiet) {
        ActionRow("Desde", hhmm(n.quietStart)) { timeFor = "quietStart" }
        ActionRow("Hasta", hhmm(n.quietEnd)) { timeFor = "quietEnd" }
    }
    if (NoticeKind.GOAL in n.kinds) {
        Section("Recordatorios de objetivos")
        ReminderFrequency.entries.forEach { f ->
            RadioRow(f.label, null, n.reminderFrequency == f) { scope.launch { repo.setNoticeReminders(f, n.reminderMinute) } }
        }
        ActionRow("Hora", hhmm(n.reminderMinute)) { timeFor = "reminder" }
    }
    Section("Obras sin fuente")
    SwitchRow(
        "Buscar fuente poco a poco",
        "Una obra por revisión y cada una como mucho una vez por semana, con tus extensiones en tu orden (MangaDex no es " +
            "obligatorio). Lo encontrado se propone en su ficha para que lo revises: nunca se cambia ni se vincula solo.",
        n.trackUnsourced,
    ) { scope.launch { repo.setNoticeTrackUnsourced(it) } }
    Section("Historial de avisos")
    NoticePrefs.RETENTION_OPTIONS.forEach { days ->
        RadioRow("Conservar $days días", if (days == 90) "De serie" else null, n.retentionDays == days) { scope.launch { repo.setNoticeRetention(days) } }
    }
    Text(
        "Android decide la hora exacta (ahorro de batería, sin conexión): no se garantiza que un aviso salga al minuto. " +
            "Si Android no deja avisar, todo sigue en el historial.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
    NoticeExceptions()
    NoticeTestSection(n)
    timeFor?.let { which ->
        val initial = when (which) {
            "digest" -> n.digestMinute
            "quietStart" -> n.quietStart
            "quietEnd" -> n.quietEnd
            else -> n.reminderMinute
        }
        val state = rememberTimePickerState(initial / 60, initial % 60, is24Hour = true)
        AlertDialog(
            onDismissRequest = { timeFor = null },
            text = { TimePicker(state) },
            confirmButton = {
                TextButton(onClick = {
                    val m = state.hour * 60 + state.minute
                    scope.launch {
                        when (which) {
                            "digest" -> repo.setNoticeDigestMinute(m)
                            "quietStart" -> repo.setNoticeQuietHours(m, n.quietEnd)
                            "quietEnd" -> repo.setNoticeQuietHours(n.quietStart, m)
                            else -> repo.setNoticeReminders(n.reminderFrequency, m)
                        }
                    }
                    timeFor = null
                }) { Text("Aceptar") }
            },
            dismissButton = { TextButton(onClick = { timeFor = null }) { Text("Cancelar") } },
        )
    }
}

/**
 * M8.1 §1.11: «Probar notificaciones». Avisos marcados como prueba, con una obra y un capítulo que ya lees (no se cambia
 * nada), para ver cómo llegan, abrir la ficha o el lector desde ellos y verlos en el historial. Se borran con un botón.
 */
@Composable
private fun NoticeTestSection(prefs: NoticePrefs) {
    val context = LocalContext.current
    val repository = context.appContainer.repository
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    fun send(what: com.mangamanhwa.app.data.notices.NoticeTest.What) = scope.launch {
        message = com.mangamanhwa.app.data.notices.NoticeTest.send(context, repository, prefs, what)
    }
    Section("Probar notificaciones")
    Text(
        "Para comprobar los avisos sin esperar a un capítulo de verdad. Usan la última obra que leíste (si no, una de tu " +
            "Biblioteca) y se marcan como [Prueba]: no cambian tu progreso, tus estadísticas, tus descargas ni la programación, " +
            "no consultan internet y no envían nada a MyAnimeList. Respetan tus ajustes: si un aviso real no saldría, se explica por qué.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp),
    )
    ActionRow("Aviso individual de prueba", "Un capítulo: tócalo para abrir la ficha o pulsa «Leer»") { send(com.mangamanhwa.app.data.notices.NoticeTest.What.SINGLE) }
    ActionRow("Aviso agrupado de prueba", "Dos avisos en uno: abre el historial") { send(com.mangamanhwa.app.data.notices.NoticeTest.What.GROUPED) }
    ActionRow(
        "Aviso de prueba con dos capítulos",
        "Una obra con dos capítulos (dos que ya abriste): abre uno y el aviso dice cuál queda; abre el otro y se da por leído",
    ) { send(com.mangamanhwa.app.data.notices.NoticeTest.What.TWO_CHAPTERS) }
    ActionRow("Recordatorio de objetivo de prueba", "Abre Biblioteca › Resumen › Objetivos") { send(com.mangamanhwa.app.data.notices.NoticeTest.What.GOAL) }
    ActionRow(
        "Aviso de prueba dentro de 1 minuto",
        "Queda «en espera» en el historial: pruébalo con Shiori cerrada, o bórralo antes para ver que no llega (como un aviso retenido por las horas de silencio)",
    ) {
        scope.launch { message = com.mangamanhwa.app.data.notices.NoticeTest.schedule(context, repository) }
    }
    ActionRow("Borrar avisos de prueba", "Del historial y de Android, también la prueba programada que aún no ha llegado") {
        scope.launch {
            val n = com.mangamanhwa.app.data.notices.NoticeTest.clear(context, repository)
            message = if (n == 0) "No hay avisos de prueba." else "Borrados $n avisos de prueba."
        }
    }
    message?.let {
        AlertDialog(
            onDismissRequest = { message = null },
            title = { Text("Probar notificaciones") },
            text = { Text(it) },
            confirmButton = { TextButton(onClick = { message = null }) { Text("Aceptar") } },
        )
    }
}

/** Las obras con una excepción propia (se ponen desde su ficha), para verlas y quitarlas aquí. */
@Composable
private fun NoticeExceptions() {
    val repository = LocalContext.current.appContainer.repository
    val scope = rememberCoroutineScope()
    val rows by remember {
        combine(repository.tracking.observeAll(), repository.observeLibrary()) { tracking, library ->
            val titles = library.associate { it.mangaId to it.title }
            tracking.filter { it.noticeMode != null || it.mutedUntil != null }.mapNotNull { t -> titles[t.workId]?.let { t to it } }
        }
    }.collectAsStateWithLifecycle(emptyList())
    if (rows.isEmpty()) return
    Section("Excepciones por obra")
    rows.forEach { (t, title) ->
        val now = System.currentTimeMillis()
        val what = listOfNotNull(
            WorkNoticeMode.from(t.noticeMode)?.label,
            t.mutedUntil?.takeIf { it > now }?.let { NoticePolicy.blockedReason(NoticeKind.CHAPTERS, NoticePrefs(), null, it, now) },
        ).ifEmpty { listOf("Silencio terminado") }.joinToString(" · ")
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.foundation.layout.Column(Modifier.weight(1f).padding(start = 16.dp, top = 8.dp, bottom = 8.dp)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                Text(what, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = { scope.launch { repository.tracking.setNoticePrefs(t.workId, null, null) } }) { Text("Quitar") }
        }
    }
}
