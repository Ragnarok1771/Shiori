package com.mangamanhwa.app.ui.library

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.border
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mangamanhwa.app.data.stats.DayRange
import com.mangamanhwa.app.data.stats.GoalPeriod
import com.mangamanhwa.app.data.stats.GoalResult
import com.mangamanhwa.app.data.stats.GoalState
import com.mangamanhwa.app.data.stats.GoalType
import com.mangamanhwa.app.data.stats.Goals
import com.mangamanhwa.app.data.stats.ReadingGoalEntity
import com.mangamanhwa.app.ui.components.LoadingBox
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

const val GOALS_SCROLL_TAG = "goals-scroll"
const val GOAL_NEW_TAG = "goal-new"
const val GOAL_NAME_TAG = "goal-name"
const val GOAL_TARGET_TAG = "goal-target"
const val GOAL_SAVE_TAG = "goal-save"
internal fun goalTag(id: String) = "goal:$id"
internal fun goalTypeTag(t: GoalType) = "goal-type:${t.name}"
internal fun goalPeriodTag(p: GoalPeriod) = "goal-period:${p.name}"

/** Cuánto se ha propuesto: «20 capítulos por semana», «1 h 30 min al día». */
internal fun goalText(g: ReadingGoalEntity): String {
    val type = GoalType.valueOf(g.type)
    val period = GoalPeriod.valueOf(g.period)
    return "${type.unit(g.target)} ${period.each}"
}

private fun resultLine(r: GoalResult, type: GoalType): String =
    "${rangeLabel(DayRange(r.from, r.to))}: ${type.unit(r.value)} de ${type.unit(r.target)} · " +
        when {
            r.met -> "conseguido"
            r.partial -> "finalizado antes de acabar"
            else -> "no alcanzado"
        }

/**
 * M7 §8: objetivos opcionales (ninguno por defecto, sin avisos ni notificaciones). El progreso se calcula de la
 * actividad real registrada; eliminar un objetivo no toca ningún dato de lectura.
 */
@Composable
internal fun GoalsSection(viewModel: LibraryViewModel) {
    val goals by viewModel.goals.collectAsStateWithLifecycle()
    val activity by viewModel.activity.collectAsStateWithLifecycle()
    val day by com.mangamanhwa.app.data.Today.day.collectAsStateWithLifecycle()
    val list = goals ?: return LoadingBox()
    val daily = activity?.index?.daily ?: return LoadingBox()
    val today = day.date
    var editing by remember { mutableStateOf<ReadingGoalEntity?>(null) }
    var creating by rememberSaveable { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<ReadingGoalEntity?>(null) }
    var finishing by remember { mutableStateOf<ReadingGoalEntity?>(null) }

    // M8.1 §1.6: el objetivo de un aviso se muestra y se señala un momento.
    val focus by LibraryTabs.goal.collectAsStateWithLifecycle()
    LaunchedEffect(focus, list) {
        val id = focus ?: return@LaunchedEffect
        if (id.isNotEmpty() && list.any { it.id == id }) kotlinx.coroutines.delay(2_500)
        LibraryTabs.goal.compareAndSet(id, null)
    }

    val current = list.filter { it.state != GoalState.FINISHED.name && !Goals.expired(it, today) }
        .sortedBy { it.createdAt }
    val ended = list.filter { it !in current }.sortedByDescending { it.finishedAt ?: it.updatedAt }

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxSize()
            .testTag(GOALS_SCROLL_TAG)
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
    ) {
        Text(
            "Objetivos opcionales: tú decides si quieres alguno. Cuentan solo la lectura real (en el lector), no lo " +
                "marcado a mano ni lo importado. Los recordatorios también son opcionales (Ajustes › Calendario y avisos; " +
                "apagados de serie).",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(onClick = { creating = true }, modifier = Modifier.testTag(GOAL_NEW_TAG)) { Text("Nuevo objetivo") }

        if (current.isEmpty()) {
            Text("No tienes objetivos en curso.", style = MaterialTheme.typography.bodyMedium)
        }
        current.forEach { g ->
            val type = GoalType.valueOf(g.type)
            val p = remember(g, today, daily) { Goals.progress(g, today, daily) }
            Card(g.name) {
                Column(Modifier.focusedGoal(g.id == focus).testTag(goalTag(g.id))) {
                    Text(
                        goalText(g) + if (g.state == GoalState.PAUSED.name) " · En pausa" else "",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (p != null) {
                        Spacer(Modifier.height(8.dp))
                        val summary = "${type.unit(p.value)} de ${type.unit(p.target)}" +
                            (if (p.met) " · conseguido" else " · faltan ${type.unit(p.remaining)}")
                        LinearProgressIndicator(
                            progress = { p.fraction },
                            modifier = Modifier.fillMaxWidth().semantics { contentDescription = summary },
                            color = com.mangamanhwa.app.ui.theme.categoryColor(com.mangamanhwa.app.ui.theme.ThemeColor.PROGRESS),
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(summary, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                        Text(
                            "${rangeLabel(DayRange(p.from, p.to))} · " +
                                if (p.daysLeft == 1) "queda hoy" else "quedan ${p.daysLeft} días (hoy incluido)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { editing = g }) { Text("Editar") }
                        // La hora del toque, no la de la última vez que se dibujó la tarjeta.
                        if (g.state == GoalState.PAUSED.name) {
                            OutlinedButton(onClick = { viewModel.saveGoal(Goals.resume(g, System.currentTimeMillis(), daily)) }) { Text("Reanudar") }
                        } else {
                            OutlinedButton(onClick = { viewModel.saveGoal(Goals.pause(g, System.currentTimeMillis(), daily)) }) { Text("Pausar") }
                        }
                        OutlinedButton(onClick = { finishing = g }) { Text("Finalizar") }
                        TextButton(onClick = { deleting = g }) { Text("Eliminar") }
                    }
                    val past = remember(g, today, daily) { Goals.history(g, today, daily, day.zone) }
                    if (past.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text("Periodos anteriores", style = MaterialTheme.typography.labelLarge)
                        past.take(HISTORY_SHOWN).forEach { Text(resultLine(it, type), style = MaterialTheme.typography.bodySmall) }
                        if (past.size > HISTORY_SHOWN) {
                            Text("y ${past.size - HISTORY_SHOWN} más", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        if (ended.isNotEmpty()) {
            Card("Historial de objetivos") {
                ended.forEach { g ->
                    val type = GoalType.valueOf(g.type)
                    val past = remember(g, today, daily) { Goals.history(g, today, daily, day.zone) }
                    Column(Modifier.focusedGoal(g.id == focus).padding(vertical = 6.dp).testTag(goalTag(g.id))) {
                        Text(g.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(
                            goalText(g) + " · " + (if (g.state == GoalState.FINISHED.name) "finalizado" else "intervalo terminado") +
                                " · ${past.count { it.met }} de ${past.size} ${if (past.size == 1) "periodo conseguido" else "periodos conseguidos"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        past.take(HISTORY_SHOWN).forEach { Text(resultLine(it, type), style = MaterialTheme.typography.bodySmall) }
                        if (past.size > HISTORY_SHOWN) Text("y ${past.size - HISTORY_SHOWN} más", style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = { deleting = g }) { Text("Eliminar") }
                    }
                }
            }
        }
    }

    if (creating || editing != null) {
        GoalDialog(
            initial = editing,
            today = today,
            onDismiss = { creating = false; editing = null },
            onSave = { viewModel.saveGoal(it); creating = false; editing = null },
        )
    }
    deleting?.let { g ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("¿Eliminar «${g.name}»?") },
            text = { Text("Se borra el objetivo y su historial. Tus lecturas, tiempos y estadísticas no cambian.") },
            confirmButton = { TextButton(onClick = { viewModel.deleteGoal(g.id); deleting = null }) { Text("Eliminar") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancelar") } },
        )
    }
    finishing?.let { g ->
        AlertDialog(
            onDismissRequest = { finishing = null },
            title = { Text("¿Finalizar «${g.name}»?") },
            text = { Text("Deja de contar desde hoy y pasa al historial con su resultado. No se puede reanudar.") },
            confirmButton = {
                TextButton(onClick = { viewModel.saveGoal(Goals.finish(g, System.currentTimeMillis(), daily)); finishing = null }) { Text("Finalizar") }
            },
            dismissButton = { TextButton(onClick = { finishing = null }) { Text("Cancelar") } },
        )
    }
}

private const val HISTORY_SHOWN = 6

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GoalDialog(initial: ReadingGoalEntity?, today: LocalDate, onDismiss: () -> Unit, onSave: (ReadingGoalEntity) -> Unit) {
    var name by rememberSaveable { mutableStateOf(initial?.name.orEmpty()) }
    var type by rememberSaveable { mutableStateOf(initial?.type?.let(GoalType::valueOf) ?: GoalType.CHAPTERS) }
    var period by rememberSaveable { mutableStateOf(initial?.period?.let(GoalPeriod::valueOf) ?: GoalPeriod.WEEK) }
    // Los de tiempo se escriben en minutos.
    var amount by rememberSaveable { mutableStateOf(initial?.target?.toString().orEmpty()) }
    var from by rememberSaveable { mutableStateOf(initial?.takeIf { it.period == GoalPeriod.CUSTOM.name }?.startDay) }
    var to by rememberSaveable { mutableStateOf(initial?.endDay) }
    var pick by remember { mutableStateOf(false) }
    val target = amount.trim().toIntOrNull() ?: 0
    val start = from?.let(LocalDate::ofEpochDay)
    val end = to?.let(LocalDate::ofEpochDay)
    val problem = Goals.problem(type, period, target, start, end)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Nuevo objetivo" else "Editar objetivo") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    name, { name = it.take(60) }, label = { Text("Nombre (opcional)") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag(GOAL_NAME_TAG),
                )
                Text("Qué cuenta", style = MaterialTheme.typography.labelLarge)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    GoalType.entries.forEach { t ->
                        FilterChip(type == t, { type = t }, { Text(t.label) }, Modifier.testTag(goalTypeTag(t)))
                    }
                }
                OutlinedTextField(
                    amount, { v -> amount = v.filter(Char::isDigit).take(6) },
                    label = { Text(if (type == GoalType.MINUTES) "Minutos" else "Cantidad") },
                    supportingText = { if (type == GoalType.MINUTES && target > 0) Text(GoalType.MINUTES.unit(target)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth().testTag(GOAL_TARGET_TAG),
                )
                Text("Periodo", style = MaterialTheme.typography.labelLarge)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    GoalPeriod.entries.forEach { p ->
                        FilterChip(period == p, { period = p; if (p == GoalPeriod.CUSTOM && from == null) pick = true }, { Text(p.label) }, Modifier.testTag(goalPeriodTag(p)))
                    }
                }
                if (period == GoalPeriod.CUSTOM) {
                    OutlinedButton(onClick = { pick = true }) {
                        Text(if (start != null && end != null) rangeLabel(DayRange(start, end)) else "Elegir los días")
                    }
                } else {
                    Text(
                        "Cuenta el periodo natural entero (la semana de lunes a domingo, el mes, el año), también lo leído antes de crearlo.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (initial != null) {
                    Text(
                        "Al cambiarlo, sus periodos anteriores se vuelven a calcular con los datos nuevos.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (problem != null && amount.isNotEmpty()) {
                    Text(problem, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = problem == null,
                modifier = Modifier.testTag(GOAL_SAVE_TAG),
                onClick = {
                    val now = System.currentTimeMillis()
                    val shownName = name.trim().ifEmpty { "${type.label} ${period.each}" }
                    val custom = period == GoalPeriod.CUSTOM
                    onSave(
                        (initial ?: ReadingGoalEntity(java.util.UUID.randomUUID().toString(), shownName, type.name, target, period.name, today.toEpochDay(), null, now))
                            .copy(
                                name = shownName,
                                type = type.name,
                                target = target,
                                period = period.name,
                                startDay = if (custom) from!! else initial?.startDay?.takeIf { initial.period != GoalPeriod.CUSTOM.name } ?: today.toEpochDay(),
                                endDay = if (custom) to else null,
                                updatedAt = now,
                            ),
                    )
                },
            ) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )

    if (pick) {
        val state = rememberDateRangePickerState(
            initialSelectedStartDateMillis = from?.let { it * 86_400_000L },
            initialSelectedEndDateMillis = to?.let { it * 86_400_000L },
        )
        fun date(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
        DatePickerDialog(
            onDismissRequest = { pick = false },
            confirmButton = {
                TextButton(enabled = state.selectedStartDateMillis != null, onClick = {
                    val f = date(state.selectedStartDateMillis!!)
                    from = f.toEpochDay()
                    to = (state.selectedEndDateMillis?.let(::date) ?: f).toEpochDay()
                    pick = false
                }) { Text("Aceptar") }
            },
            dismissButton = { TextButton(onClick = { pick = false }) { Text("Cancelar") } },
        ) {
            DateRangePicker(state, Modifier.weight(1f), title = { Text("Días del objetivo", Modifier.padding(start = 24.dp, top = 16.dp)) })
        }
    }
}

/** M8.1 §1.6: el objetivo que abrió un aviso: se desplaza hasta él y se resalta con un borde. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun Modifier.focusedGoal(focused: Boolean): Modifier {
    if (!focused) return this
    val requester = remember { BringIntoViewRequester() }
    LaunchedEffect(Unit) { requester.bringIntoView() }
    return this
        .bringIntoViewRequester(requester)
        .border(2.dp, MaterialTheme.colorScheme.primary, androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
        .padding(6.dp)
        .semantics { stateDescription = "Objetivo del aviso" }
}
