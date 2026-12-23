package com.mangamanhwa.app.data.stats

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/**
 * M7 §8: un objetivo de lectura propio. Su progreso no se guarda: se calcula de la actividad registrada (así no se
 * desincroniza al restaurar una copia). [id] propio (no autoincremental) para que restaurar dos veces no lo duplique.
 * Días = días desde 1970. [pauses], separadas por comas: desde M7.1 "t<inicio>/<leído ese día>/<fin>/<leído ese día>" con la
 * hora exacta (ms) y el tiempo leído ese día al pausar y al reanudar; las de la v1.0.223, "inicioDía:finDía" (por días).
 * Un fin vacío es la pausa en curso. Finalizar un objetivo activo añade una pausa sin fin (congela su resultado).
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
    /** M7.1: momento de cada capítulo leído en el lector, ordenado (para pausas a mitad de día). */
    val readsAt: List<Long> = emptyList(),
    /** M7.1: obra y momento de cada obra terminada. */
    val doneAt: List<Pair<String, Long>> = emptyList(),
    val zone: java.time.ZoneId = java.time.ZoneId.systemDefault(),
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

    /**
     * Lo hecho entre [from] y [to] (ambos incluidos), sin lo hecho durante las pausas: [pauses] con su hora exacta (M7.1)
     * y [paused], los días en pausa de las de la v1.0.223. Minutos enteros en los de tiempo.
     */
    fun valueIn(
        type: GoalType,
        from: LocalDate,
        to: LocalDate,
        activity: DailyActivity,
        paused: (LocalDate) -> Boolean = { false },
        pauses: List<Pause> = emptyList(),
    ): Int {
        val z = activity.zone
        var chapters = 0
        var millis = 0L
        var days = 0
        val works = HashSet<String>()
        var d = from
        while (!d.isAfter(to)) {
            if (paused(d)) { d = d.plusDays(1); continue }
            var dayChapters = activity.chapters[d] ?: 0
            val dayTotal = activity.millis[d] ?: 0
            var dayMillis = dayTotal
            var dayWorks = activity.worksDone[d].orEmpty()
            val start = d.atStartOfDay(z).toInstant().toEpochMilli()
            val end = d.plusDays(1).atStartOfDay(z).toInstant().toEpochMilli()
            // Lo que cae dentro de cada pausa ese día (una pausa puede empezar y acabar a mitad de día, varias veces).
            val cuts = pauses.mapNotNull { p ->
                val a = maxOf(p.start, start)
                val b = minOf(p.end ?: Long.MAX_VALUE, end)
                if (a < b) Triple(p, a, b) else null
            }
            if (cuts.isNotEmpty()) {
                dayChapters -= cuts.sumOf { (_, a, b) -> countIn(activity.readsAt, a, b) }
                dayMillis -= cuts.sumOf { (p, _, _) -> p.millisOn(d, dayTotal, z) }
                dayWorks = activity.doneAt.filter { (_, at) -> at in start until end && cuts.none { (_, a, b) -> at in a until b } }
                    .mapTo(HashSet()) { it.first }
                dayChapters = dayChapters.coerceAtLeast(0)
                dayMillis = dayMillis.coerceAtLeast(0)
            }
            chapters += dayChapters
            millis += dayMillis
            if (dayChapters > 0 || dayMillis > 0) days++
            works.addAll(dayWorks)
            d = d.plusDays(1)
        }
        return when (type) {
            GoalType.CHAPTERS -> chapters
            GoalType.MINUTES -> (millis / 60_000).toInt()
            GoalType.DAYS -> days
            GoalType.WORKS -> works.size
        }
    }

    /**
     * Una pausa con su hora exacta (M7.1): de [start] a [end] (ms; null = sigue), con el tiempo leído el día de la pausa
     * hasta pausar ([startDayMs]) y el día de la reanudación hasta reanudar ([endDayMs]): el tiempo se guarda por días.
     */
    data class Pause(val start: Long, val startDayMs: Long, val end: Long?, val endDayMs: Long) {
        /** Tiempo leído durante la pausa el día [d] (con [total] leído ese día). */
        fun millisOn(d: LocalDate, total: Long, zone: java.time.ZoneId): Long {
            val first = dayOf(start, zone)
            val last = end?.let { dayOf(it, zone) }
            val v = when {
                d == first && d == last -> endDayMs - startDayMs
                d == first -> total - startDayMs
                d == last -> endDayMs
                else -> total
            }
            return v.coerceIn(0, total)
        }

        fun encode() = "t$start/$startDayMs/${end ?: ""}/${if (end == null) "" else endDayMs}"
    }

    private fun entries(goal: ReadingGoalEntity) = goal.pauses.split(',').filter { it.isNotBlank() }

    /** Las pausas con hora exacta (desde M7.1). */
    fun pausesOf(goal: ReadingGoalEntity): List<Pause> = entries(goal).filter { it.startsWith("t") }.mapNotNull {
        val f = it.drop(1).split('/')
        val start = f.getOrNull(0)?.toLongOrNull() ?: return@mapNotNull null
        Pause(start, f.getOrNull(1)?.toLongOrNull() ?: 0, f.getOrNull(2)?.toLongOrNull(), f.getOrNull(3)?.toLongOrNull() ?: 0)
    }

    /** Las pausas de la v1.0.223, por días: empezaban el día siguiente a pausar y acababan el día antes de reanudar. */
    private fun dayRanges(goal: ReadingGoalEntity): List<Pair<Long, Long?>> = entries(goal).filter { !it.startsWith("t") }.mapNotNull {
        val (s, e) = it.split(':').takeIf { p -> p.size == 2 } ?: return@mapNotNull null
        (s.toLongOrNull() ?: return@mapNotNull null) to e.toLongOrNull()
    }

    private fun pausedOn(goal: ReadingGoalEntity): (LocalDate) -> Boolean {
        val ranges = dayRanges(goal).takeIf { it.isNotEmpty() } ?: return { false }
        return { d -> d.toEpochDay().let { e -> ranges.any { (s, end) -> s <= e && (end == null || e < end) } } }
    }

    /** Lo hecho entre [from] y [to] sin lo de sus pausas (de las dos clases). */
    private fun counted(goal: ReadingGoalEntity, from: LocalDate, to: LocalDate, activity: DailyActivity) =
        valueIn(GoalType.valueOf(goal.type), from, to, activity, pausedOn(goal), pausesOf(goal))

    /** Estuvo en pausa todo el periodo (pausada antes de empezar y sin reanudar hasta después de acabar). */
    private fun pausedThroughout(goal: ReadingGoalEntity, from: LocalDate, to: LocalDate, zone: java.time.ZoneId): Boolean {
        val start = from.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = to.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return dayRanges(goal).any { (s, e) -> s <= from.toEpochDay() && (e == null || e > to.toEpochDay()) } ||
            pausesOf(goal).any { p -> p.start <= start && (p.end == null || p.end >= end) }
    }

    /** Número de momentos de [sorted] en [from, to). */
    private fun countIn(sorted: List<Long>, from: Long, to: Long): Int {
        fun lower(x: Long): Int {
            var lo = 0
            var hi = sorted.size
            while (lo < hi) { val m = (lo + hi) ushr 1; if (sorted[m] < x) lo = m + 1 else hi = m }
            return lo
        }
        return lower(to) - lower(from)
    }

    /** El intervalo personalizado ya terminó (cuenta como finalizado aunque no se pulsara «Finalizar»). */
    fun expired(goal: ReadingGoalEntity, today: LocalDate): Boolean =
        goal.period == GoalPeriod.CUSTOM.name && goal.endDay != null && today.toEpochDay() > goal.endDay

    /** El periodo en curso; null si el objetivo está finalizado o su intervalo ya pasó. */
    fun progress(goal: ReadingGoalEntity, today: LocalDate, activity: DailyActivity): GoalProgress? {
        if (goal.state == GoalState.FINISHED.name || expired(goal, today)) return null
        val (from, to) = periodOf(goal, today)
        if (today.isBefore(from)) return GoalProgress(from, to, 0, goal.target, (to.toEpochDay() - from.toEpochDay() + 1).toInt())
        val value = counted(goal, from, minOf(to, today), activity)
        return GoalProgress(from, to, value, goal.target, (to.toEpochDay() - today.toEpochDay() + 1).toInt())
    }

    /**
     * Los periodos ya cerrados (el más reciente primero), sin los que estuvo en pausa entero. Si se finalizó, el último
     * periodo cuenta hasta el día en que se finalizó ([GoalResult.partial] si no había acabado).
     */
    fun history(goal: ReadingGoalEntity, today: LocalDate, activity: DailyActivity, zone: java.time.ZoneId): List<GoalResult> {
        val finishedDay = goal.finishedAt?.let { dayOf(it, zone) }?.takeIf { goal.state == GoalState.FINISHED.name }
        if (goal.period == GoalPeriod.CUSTOM.name) {
            val (from, to) = periodOf(goal, today)
            val end = finishedDay?.let { minOf(it, to) } ?: to.takeIf { today.isAfter(it) } ?: return emptyList()
            if (end.isBefore(from) || pausedThroughout(goal, from, to, zone)) return emptyList()
            return listOf(GoalResult(from, to, counted(goal, from, end, activity), goal.target, partial = end.isBefore(to)))
        }
        val out = ArrayList<GoalResult>()
        var (from, to) = periodOf(goal, LocalDate.ofEpochDay(goal.startDay))
        val last = finishedDay ?: today.minusDays(1)
        while (!from.isAfter(last)) {
            val closedEarly = finishedDay != null && finishedDay.isBefore(to)
            if (!closedEarly && !to.isBefore(today) && finishedDay == null) break
            if (!pausedThroughout(goal, from, to, zone)) {
                val end = if (closedEarly) finishedDay!! else to
                out += GoalResult(from, to, counted(goal, from, end, activity), goal.target, partial = closedEarly)
            }
            val next = periodOf(goal, to.plusDays(1))
            from = next.first
            to = next.second
        }
        return out.asReversed()
    }

    /** Tiempo leído hoy hasta ahora (lo que ya se ha guardado). */
    private fun readToday(now: Long, activity: DailyActivity) = activity.millis[dayOf(now, activity.zone)] ?: 0

    /** Pausar deja de contar desde ahora mismo (M7.1; antes, desde el día siguiente). */
    fun pause(goal: ReadingGoalEntity, now: Long, activity: DailyActivity): ReadingGoalEntity =
        if (goal.state != GoalState.ACTIVE.name) goal
        else goal.copy(state = GoalState.PAUSED.name, pauses = (entries(goal) + Pause(now, readToday(now, activity), null, 0).encode()).joinToString(","), updatedAt = now)

    /** Reanudar vuelve a contar desde ahora mismo. Una pausa de la v1.0.223 se cierra como entonces (por días). */
    fun resume(goal: ReadingGoalEntity, now: Long, activity: DailyActivity): ReadingGoalEntity {
        if (goal.state != GoalState.PAUSED.name) return goal
        val today = dayOf(now, activity.zone).toEpochDay()
        val parts = entries(goal).map { e ->
            when {
                e.startsWith("t") && e.endsWith("//") -> pausesOf(goal.copy(pauses = e)).single().copy(end = now, endDayMs = readToday(now, activity)).encode()
                !e.startsWith("t") && e.endsWith(":") -> "$e$today"
                else -> e
            }
        }
        return goal.copy(state = GoalState.ACTIVE.name, pauses = parts.joinToString(","), updatedAt = now)
    }

    /** Finalizar congela el resultado en este momento: lo que se lea después ese mismo día ya no cuenta. */
    fun finish(goal: ReadingGoalEntity, now: Long, activity: DailyActivity): ReadingGoalEntity = when (goal.state) {
        GoalState.FINISHED.name -> goal
        GoalState.ACTIVE.name -> pause(goal, now, activity).copy(state = GoalState.FINISHED.name, finishedAt = now)
        else -> goal.copy(state = GoalState.FINISHED.name, finishedAt = now, updatedAt = now) // en pausa: ya no contaba
    }
}
