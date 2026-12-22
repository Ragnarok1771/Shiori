package com.mangamanhwa.app.data.stats

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/**
 * M7 §8: un objetivo de lectura propio. Su progreso no se guarda: se calcula de la actividad registrada (así no se
 * desincroniza al restaurar una copia). [id] propio (no autoincremental) para que restaurar dos veces no lo duplique.
 * Días = días desde 1970. [pauses]: "inicio:fin" separados por comas; un fin vacío es la pausa en curso.
 */
@Serializable
@Entity(tableName = "reading_goals")
data class ReadingGoalEntity(
    @PrimaryKey val id: String,
    val name: String,
    val type: String,
    val target: Int,
    val period: String,
    /** Día en que empieza a contar: el de creación o, en un intervalo personalizado, su primer día. */
    val startDay: Long,
    /** Último día de un intervalo personalizado (null en los demás). */
    val endDay: Long? = null,
    val createdAt: Long,
    val state: String = GoalState.ACTIVE.name,
    val pauses: String = "",
    val finishedAt: Long? = null,
    val updatedAt: Long = createdAt,
)

enum class GoalType(val label: String, val unit: (Int) -> String) {
    CHAPTERS("Leer capítulos", { if (it == 1) "1 capítulo" else "$it capítulos" }),
    MINUTES("Tiempo de lectura", { formatMinutes(it) }),
    DAYS("Días de lectura", { if (it == 1) "1 día" else "$it días" }),
    WORKS("Terminar obras", { if (it == 1) "1 obra" else "$it obras" }),
}

enum class GoalPeriod(val label: String, val each: String) {
    DAY("Diario", "al día"),
    WEEK("Semanal", "por semana"),
    MONTH("Mensual", "al mes"),
    YEAR("Anual", "al año"),
    CUSTOM("Intervalo personalizado", "en el intervalo"),
}

enum class GoalState(val label: String) { ACTIVE("Activo"), PAUSED("En pausa"), FINISHED("Finalizado") }

fun formatMinutes(minutes: Int): String = when {
    minutes < 60 -> "$minutes min"
    minutes % 60 == 0 -> "${minutes / 60} h"
    else -> "${minutes / 60} h ${minutes % 60} min"
}

/** Lo leído cada día (solo actividad real: lector y relecturas; nunca importaciones). */
data class DailyActivity(
    val chapters: Map<LocalDate, Int> = emptyMap(),
    val millis: Map<LocalDate, Long> = emptyMap(),
    /** Obras que pasaste a «Completado» cada día (desde M7). */
    val worksDone: Map<LocalDate, Set<String>> = emptyMap(),
) {
    fun active(day: LocalDate): Boolean = (chapters[day] ?: 0) > 0 || (millis[day] ?: 0) > 0
}

/** Un periodo de un objetivo con su resultado. [partial]: se finalizó antes de que acabara. */
data class GoalResult(val from: LocalDate, val to: LocalDate, val value: Int, val target: Int, val partial: Boolean = false) {
    val met: Boolean get() = value >= target
}

/** El periodo en curso: lo hecho, lo que falta y los días que quedan (hoy incluido). */
data class GoalProgress(val from: LocalDate, val to: LocalDate, val value: Int, val target: Int, val daysLeft: Int) {
    val met: Boolean get() = value >= target
    val remaining: Int get() = (target - value).coerceAtLeast(0)
    val fraction: Float get() = if (target <= 0) 1f else (value.toFloat() / target).coerceIn(0f, 1f)
}

object Goals {
    /** Por qué no se puede guardar así (null = se puede). */
    fun problem(type: GoalType, period: GoalPeriod, target: Int, start: LocalDate?, end: LocalDate?): String? {
        if (target < 1) return "La cantidad tiene que ser al menos 1."
        if (period == GoalPeriod.CUSTOM) {
            if (start == null || end == null) return "Elige el primer y el último día del intervalo."
            if (end.isBefore(start)) return "El último día no puede ser anterior al primero."
        }
        if (type == GoalType.DAYS) {
            val max = when (period) {
                GoalPeriod.DAY -> return "«Días de lectura» necesita un periodo de más de un día."
                GoalPeriod.WEEK -> 7
                GoalPeriod.MONTH -> 31
                GoalPeriod.YEAR -> 366
                GoalPeriod.CUSTOM -> (end!!.toEpochDay() - start!!.toEpochDay() + 1).toInt()
            }
            if (target > max) return "Ese periodo tiene como mucho $max días."
        }
        return null
    }

    /** El periodo natural que contiene [day] (semana de lunes a domingo). */
    fun periodOf(goal: ReadingGoalEntity, day: LocalDate): Pair<LocalDate, LocalDate> = when (GoalPeriod.valueOf(goal.period)) {
        GoalPeriod.DAY -> day to day
        GoalPeriod.WEEK -> day.with(TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY)).let { it to it.plusDays(6) }
        GoalPeriod.MONTH -> day.withDayOfMonth(1) to day.with(TemporalAdjusters.lastDayOfMonth())
        GoalPeriod.YEAR -> day.withDayOfYear(1) to day.with(TemporalAdjusters.lastDayOfYear())
        GoalPeriod.CUSTOM -> LocalDate.ofEpochDay(goal.startDay) to LocalDate.ofEpochDay(goal.endDay ?: goal.startDay)
    }

    /** Lo hecho entre [from] y [to] (ambos incluidos), sin los días [paused]. Minutos enteros en los de tiempo. */
    fun valueIn(type: GoalType, from: LocalDate, to: LocalDate, activity: DailyActivity, paused: (LocalDate) -> Boolean = { false }): Int {
        var chapters = 0
        var millis = 0L
        var days = 0
        val works = HashSet<String>()
        var d = from
        while (!d.isAfter(to)) {
            if (paused(d)) { d = d.plusDays(1); continue }
            chapters += activity.chapters[d] ?: 0
            millis += activity.millis[d] ?: 0
            if (activity.active(d)) days++
            activity.worksDone[d]?.let(works::addAll)
            d = d.plusDays(1)
        }
        return when (type) {
            GoalType.CHAPTERS -> chapters
            GoalType.MINUTES -> (millis / 60_000).toInt()
            GoalType.DAYS -> days
            GoalType.WORKS -> works.size
        }
    }

    private fun pauseRanges(goal: ReadingGoalEntity): List<Pair<Long, Long?>> = goal.pauses.split(',').filter { it.isNotBlank() }.map {
        val (s, e) = it.split(':')
        s.toLong() to e.toLongOrNull()
    }

    /** Mientras está en pausa no cuenta: desde el día siguiente a pausarlo hasta el día antes de reanudarlo. */
    private fun pausedOn(goal: ReadingGoalEntity): (LocalDate) -> Boolean {
        val ranges = pauseRanges(goal).takeIf { it.isNotEmpty() } ?: return { false }
        return { d -> d.toEpochDay().let { e -> ranges.any { (s, end) -> s <= e && (end == null || e < end) } } }
    }

    /** Estuvo en pausa todo el periodo (pausada antes de empezar y sin reanudar hasta después de acabar). */
    private fun pausedThroughout(goal: ReadingGoalEntity, from: LocalDate, to: LocalDate): Boolean =
        pauseRanges(goal).any { (s, e) -> s <= from.toEpochDay() && (e == null || e > to.toEpochDay()) }

    /** El intervalo personalizado ya terminó (cuenta como finalizado aunque no se pulsara «Finalizar»). */
    fun expired(goal: ReadingGoalEntity, today: LocalDate): Boolean =
        goal.period == GoalPeriod.CUSTOM.name && goal.endDay != null && today.toEpochDay() > goal.endDay

    /** El periodo en curso; null si el objetivo está finalizado o su intervalo ya pasó. */
    fun progress(goal: ReadingGoalEntity, today: LocalDate, activity: DailyActivity): GoalProgress? {
        if (goal.state == GoalState.FINISHED.name || expired(goal, today)) return null
        val (from, to) = periodOf(goal, today)
        if (today.isBefore(from)) return GoalProgress(from, to, 0, goal.target, (to.toEpochDay() - from.toEpochDay() + 1).toInt())
        val value = valueIn(GoalType.valueOf(goal.type), from, minOf(to, today), activity, pausedOn(goal))
        return GoalProgress(from, to, value, goal.target, (to.toEpochDay() - today.toEpochDay() + 1).toInt())
    }

    /**
     * Los periodos ya cerrados (el más reciente primero), sin los que estuvo en pausa entero. Si se finalizó, el último
     * periodo cuenta hasta el día en que se finalizó ([GoalResult.partial] si no había acabado).
     */
    fun history(goal: ReadingGoalEntity, today: LocalDate, activity: DailyActivity, zone: java.time.ZoneId): List<GoalResult> {
        val type = GoalType.valueOf(goal.type)
        val finishedDay = goal.finishedAt?.let { dayOf(it, zone) }?.takeIf { goal.state == GoalState.FINISHED.name }
        if (goal.period == GoalPeriod.CUSTOM.name) {
            val (from, to) = periodOf(goal, today)
            val end = finishedDay?.let { minOf(it, to) } ?: to.takeIf { today.isAfter(it) } ?: return emptyList()
            if (end.isBefore(from) || pausedThroughout(goal, from, to)) return emptyList()
            return listOf(GoalResult(from, to, valueIn(type, from, end, activity, pausedOn(goal)), goal.target, partial = end.isBefore(to)))
        }
        val out = ArrayList<GoalResult>()
        val paused = pausedOn(goal)
        var (from, to) = periodOf(goal, LocalDate.ofEpochDay(goal.startDay))
        val last = finishedDay ?: today.minusDays(1)
        while (!from.isAfter(last)) {
            val closedEarly = finishedDay != null && finishedDay.isBefore(to)
            if (!closedEarly && !to.isBefore(today) && finishedDay == null) break
            if (!pausedThroughout(goal, from, to)) {
                val end = if (closedEarly) finishedDay!! else to
                out += GoalResult(from, to, valueIn(type, from, end, activity, paused), goal.target, partial = closedEarly)
            }
            val next = periodOf(goal, to.plusDays(1))
            from = next.first
            to = next.second
        }
        return out.asReversed()
    }

    fun pause(goal: ReadingGoalEntity, today: LocalDate, now: Long): ReadingGoalEntity =
        if (goal.state != GoalState.ACTIVE.name) goal
        // La pausa empieza mañana: lo leído hoy sigue contando y el día de hoy no sale del historial.
        else goal.copy(state = GoalState.PAUSED.name, pauses = (goal.pauses.split(',').filter { it.isNotBlank() } + "${today.toEpochDay() + 1}:").joinToString(","), updatedAt = now)

    fun resume(goal: ReadingGoalEntity, today: LocalDate, now: Long): ReadingGoalEntity {
        if (goal.state != GoalState.PAUSED.name) return goal
        val parts = goal.pauses.split(',').filter { it.isNotBlank() }.map { if (it.endsWith(":")) "$it${today.toEpochDay()}" else it }
        return goal.copy(state = GoalState.ACTIVE.name, pauses = parts.joinToString(","), updatedAt = now)
    }

    fun finish(goal: ReadingGoalEntity, now: Long): ReadingGoalEntity =
        if (goal.state == GoalState.FINISHED.name) goal else goal.copy(state = GoalState.FINISHED.name, finishedAt = now, updatedAt = now)
}
