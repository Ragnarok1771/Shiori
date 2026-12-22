package com.mangamanhwa.app.ui.detail

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.mangamanhwa.app.data.stats.WorkStats
import com.mangamanhwa.app.ui.library.formatDuration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

const val WORK_STATS_TAG = "work_stats"
private val DATE = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.forLanguageTag("es"))
private fun date(d: java.time.LocalDate) = DATE.format(d).replace(".", "")

/**
 * M7 §7: «Tus estadísticas» de la obra, plegada. No se consulta nada al abrir la ficha: solo al desplegarla (así no
 * retrasa la apertura ni su animación). Lo que no se sabe se dice; nada se estima.
 */
@Composable
internal fun WorkStatsSection(pending: () -> Int?, load: suspend () -> WorkStats?) {
    var open by rememberSaveable { mutableStateOf(false) }
    var stats by remember { mutableStateOf<WorkStats?>(null) }
    var loaded by remember { mutableStateOf(false) }
    LaunchedEffect(open) {
        if (open) { stats = runCatching { load() }.getOrNull(); loaded = true }
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).testTag(WORK_STATS_TAG),
    ) {
        Column {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { open = !open }
                    .semantics { stateDescription = if (open) "Desplegado" else "Plegado" }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Text("Tus estadísticas", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Icon(if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, contentDescription = null)
            }
            AnimatedVisibility(open) {
                Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val s = stats
                    when {
                        !loaded -> Text("Cargando…", style = MaterialTheme.typography.bodySmall)
                        s == null -> Text("No se pudieron leer los datos.", style = MaterialTheme.typography.bodySmall)
                        else -> WorkStatsLines(s, pending())
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkStatsLines(s: WorkStats, pending: Int?) {
    @Composable
    fun line(label: String, value: String) = Row {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
    val zone = ZoneId.systemDefault()
    line("Capítulos leídos", s.chaptersRead.toString())
    line("Sin leer en esta fuente", pending?.toString() ?: "sin dato")
    line("Leídos en el lector", s.readerChapters.toString())
    line("Relecturas", s.rereads.toString())
    line("Primera lectura en el lector", s.firstRead?.let(::date) ?: "—")
    line("Última vez abierta", s.lastRead?.let { date(Instant.ofEpochMilli(it).atZone(zone).toLocalDate()) } ?: "—")
    line("Tiempo leyendo", if (s.timeSince == null) "—" else formatDuration(s.millis))
    line("Días leyendo", s.days.toString())
    line("Últimos 30 días", "${s.last30Chapters} cap. · ${formatDuration(s.last30Millis)}")
    Text(
        "El tiempo por obra y las relecturas se guardan desde la versión con estadísticas" +
            (s.timeSince?.let { " (aquí, desde el ${date(it)})" } ?: "") +
            ". Lo marcado a mano o importado cuenta como leído, no como lectura en el lector.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
