package com.mangamanhwa.app.data.calendar

import androidx.room.withTransaction
import kotlinx.coroutines.flow.first

import com.mangamanhwa.app.data.Chapter
import com.mangamanhwa.app.data.extensions.ExtIds
import com.mangamanhwa.app.data.ReadingStatus
import com.mangamanhwa.app.data.UpdatePattern
import com.mangamanhwa.app.data.UpdateSchedule
import com.mangamanhwa.app.data.local.AppDatabase
import com.mangamanhwa.app.data.local.LibraryEntity
import com.mangamanhwa.app.data.works.ChapterClassifier
import com.mangamanhwa.app.data.works.Coverage
import com.mangamanhwa.app.data.works.NarrativeKey
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Cómo sale una obra en el Calendario (todo lo que hace falta para mostrarla y explicarla). */
data class TrackedWork(
    val entry: LibraryEntity,
    val personal: ReadingStatus,
    val pub: PubStatus,
    val pubOrigin: Origin,
    val pubCheckedAt: Long?,
    val translation: TranslationState,
    val translationDetail: String?,
    val inclusion: Inclusion,
    val frequency: Frequency,
    val days: Set<DayOfWeek>,
    val confidence: Confidence,
    val scheduleOrigin: Origin,
    val manualSchedule: Boolean,
    val scheduleReason: String,
    /** Próxima fecha prevista (hoy incluido); null = sin fecha. */
    val next: LocalDate?,
    val lastRelease: Instant?,
    val altSource: String?,
    val altChapter: Double?,
    val autoDownload: Boolean,
    /** Ya se ha revisado alguna vez (si no, aún no hay nada que decir de su ritmo). */
    val checked: Boolean = true,
    /** Clase de programación (manual, habitual, estimada, provisional...). */
    val kind: ScheduleKind = ScheduleKind.UNKNOWN,
    /** Si hubo desacuerdo entre catálogos sobre el estado, qué dijo cada uno. */
    val pubNote: String? = null,
    /** El último cambio o pérdida del ritmo (ver [WorkTrackingEntity.scheduleChange]). */
    val scheduleChange: String? = null,
    /** Ritmo puesto a mano, o de confianza alta con la última publicación dentro de tres periodos. */
    val liveRhythm: Boolean = false,
    /** M8: regreso anunciado, puesto por ti (no es un dato de catálogo). */
    val returnDate: LocalDate? = null,
) {
    val workId: String get() = entry.mangaId

    /** Confirmada: puesta a mano o con confianza alta. Si no, estimada. */
    val confirmed: Boolean get() = manualSchedule || confidence == Confidence.HIGH

    /** Tiene una fecha que mostrar en los días del Calendario. */
    val scheduled: Boolean get() = next != null

    /**
     * M4.2 §4.1: con el estado por confirmar se queda en su día si hay un ritmo real de capítulos (estado
     * desconocido) o fiable y vivo ([liveRhythm]). Mismo criterio en el Calendario y la ficha.
     */
    val keepsDay: Boolean get() = next != null && (!inclusion.review || pub == PubStatus.UNKNOWN || liveRhythm)

    /**
     * M4.2 §4.1: por qué no tiene día fijo y qué falta para tenerlo (Calendario y diagnóstico); null si lo tiene.
     * Nunca propone una fecha: solo dice qué dato falta.
     */
    fun noDay(showEstimated: Boolean): Pair<String, String>? = when {
        keepsDay && (showEstimated || confirmed) -> null
        !checked -> "Aún no se ha revisado" to "la primera revisión (desliza hacia abajo en el Calendario)"
        !inclusion.included -> "No sale en el Calendario: ${inclusion.reason}" to "nada (se decide por su estado)"
        keepsDay -> "Fecha estimada oculta en Ajustes" to "más publicaciones el mismo día para confirmarla, o mostrar las estimadas"
        pub.paused -> "${pub.label}: no se inventa la fecha de vuelta" to "que vuelva a publicar"
        pub.ended -> "${pub.label} solo según la fuente de lectura, sin un ritmo fiable reciente" to
            "confirmarlo en un catálogo (vincular con MyAnimeList) o capítulos nuevos con ritmo"
        pub == PubStatus.DISPUTED -> "Los catálogos se contradicen y el ritmo no es fiable" to "corregir el estado a mano o un ritmo de confianza alta"
        pub == PubStatus.UPCOMING -> "Pendiente de publicación (aún no ha empezado)" to "el primer capítulo"
        frequency == Frequency.IRREGULAR -> "Publica a intervalos irregulares" to "un ritmo estable (o ponerlo a mano en la ficha › Publicación)"
        else -> scheduleReason to "más publicaciones con fecha («Revisar programación» en la ficha › Publicación busca en las fuentes vinculadas)"
    }

    companion object {
        /** Lo que dice el Calendario de una obra, sin tocar la base de datos (para las pruebas). */
        fun build(
            entry: LibraryEntity,
            tracking: WorkTrackingEntity?,
            malStatus: String?,
            malCheckedAt: Long?,
            autoDownload: Boolean,
            prefs: TrackingPrefs,
            today: LocalDate,
            catalogs: List<StatusClaim> = emptyList(),
        ): TrackedWork {
            val personal = ReadingStatus.from(entry.status)
            val malClaim = PubStatus.fromMal(malStatus)?.let { StatusClaim(Origin.MAL, it, Confidence.HIGH, checkedAt = malCheckedAt) }
            val resolution = PubStatusResolver.resolveAll(
                tracking?.manualStatus, listOfNotNull(malClaim) + catalogs, tracking?.sourceStatus, Origin.from(tracking?.sourceOrigin),
            )
            val pub = resolution.status
            val origin = resolution.origin
            val checkedAt = when (origin) {
                Origin.MANUAL -> tracking?.manualStatusAt
                Origin.MAL -> malCheckedAt
                Origin.MANGAUPDATES, Origin.ANILIST -> catalogs.firstOrNull { it.origin == origin }?.checkedAt
                Origin.NONE, Origin.CATALOGS -> null
                else -> tracking?.sourceStatusAt
            }
            val translation = TranslationState.from(tracking?.translation).takeIf { pub.ended } ?: TranslationState.UNKNOWN
            val inclusion = TrackingPolicy.decide(personal, prefs, pub, translation, autoDownload, origin)
            val manual = tracking?.scheduleManual == true
            val computed = Frequency.from(tracking?.frequency)
            // Sin datos nuevos suficientes, el día que calculó la versión anterior sirve de estimación provisional.
            val previous = Frequency.from(tracking?.prevFrequency).takeIf { it == Frequency.WEEKLY || it == Frequency.BIWEEKLY }
            val usePrevious = !manual && previous != null && (tracking?.prevDays ?: 0) != 0 &&
                PreviousSchedule.stillValid(tracking?.prevAt, today) &&
                (computed == Frequency.UNKNOWN || (computed == Frequency.IRREGULAR && (tracking?.samples ?: 0) < PreviousSchedule.ENOUGH_SAMPLES))
            val frequency = when {
                manual -> Frequency.from(tracking?.manualFrequency)
                usePrevious -> previous!!
                else -> computed
            }
            val days = DayBits.days(
                when {
                    manual -> tracking?.manualDays ?: 0
                    usePrevious -> tracking?.prevDays ?: 0
                    else -> tracking?.days ?: 0
                },
            )
            val confidence = when {
                manual -> Confidence.HIGH
                usePrevious -> Confidence.LOW
                else -> Confidence.from(tracking?.confidence)
            }
            val lastRelease = tracking?.lastRelease?.let(Instant::ofEpochMilli)
            val reference = when {
                manual -> tracking?.manualReference?.let(LocalDate::ofEpochDay)
                usePrevious -> tracking?.prevAt?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate() }
                else -> lastRelease?.atZone(ZoneId.systemDefault())?.toLocalDate()
            }
            val gap = when (frequency) {
                Frequency.MONTHLY -> if (manual) null else 30L
                else -> null
            }
            // M4.2 §4.1: «terminada» solo según la extensión (suele ser su traducción), pero con un ritmo fiable que sigue
            // vivo (puesto a mano, o confianza alta y la última publicación dentro de su periodo): conserva su día.
            val lastAt = tracking?.lastRelease?.let(Instant::ofEpochMilli)?.atZone(ZoneId.systemDefault())?.toLocalDate()
            val alive = manual || (confidence == Confidence.HIGH && lastAt != null && frequency.periodDays()?.let { !lastAt.plusDays(it * 3L).isBefore(today) } == true)
            val unconfirmedEnd = pub.ended && !TrackingPolicy.endConfirmed(origin) && alive
            // En hiatus, fuera del Calendario (p. ej. terminada) o terminada sin confirmar ni ritmo vivo: sin próxima fecha (no se inventa).
            val next = if (pub.paused || !inclusion.included || (pub.ended && !unconfirmedEnd)) {
                null
            } else {
                PublicationPattern.nextDate(frequency, days, reference, gap, today)
            }
            val reason = when {
                manual -> "Programación puesta a mano (no prueba que haya salido nada)."
                usePrevious -> "Día que calculó la versión anterior de Shiori (${tracking?.prevSource ?: "base de datos"}); provisional hasta tener publicaciones nuevas."
                else -> tracking?.scheduleReason ?: "Aún no se ha revisado."
            }
            val kind = when {
                manual -> ScheduleKind.MANUAL
                usePrevious -> ScheduleKind.PROVISIONAL
                frequency.hasDays || frequency == Frequency.MONTHLY -> when (confidence) {
                    Confidence.HIGH -> ScheduleKind.PATTERN
                    Confidence.MEDIUM -> ScheduleKind.ESTIMATED
                    else -> ScheduleKind.PROVISIONAL
                }
                frequency == Frequency.IRREGULAR -> ScheduleKind.IRREGULAR
                else -> ScheduleKind.UNKNOWN
            }
            return TrackedWork(
                entry = entry,
                personal = personal,
                pub = pub,
                pubOrigin = origin,
                pubCheckedAt = checkedAt,
                translation = translation,
                translationDetail = tracking?.translationDetail,
                inclusion = inclusion,
                frequency = frequency,
                days = days,
                confidence = confidence,
                scheduleOrigin = when {
                    manual -> Origin.MANUAL
                    usePrevious -> Origin.PREVIOUS
                    else -> Origin.from(tracking?.scheduleOrigin)
                },
                manualSchedule = manual,
                scheduleReason = reason,
                next = next,
                lastRelease = lastRelease,
                altSource = tracking?.altSource,
                altChapter = tracking?.altChapter,
                autoDownload = autoDownload,
                // Revisada con el seguimiento nuevo (lo revisado antes de actualizar no cuenta: no tiene historial).
                checked = manual || usePrevious || tracking?.computedAt != null,
                kind = kind,
                pubNote = resolution.note,
                scheduleChange = tracking?.scheduleChange,
                liveRhythm = alive,
                returnDate = tracking?.returnDate?.let(LocalDate::ofEpochDay),
            )
        }
    }
}

/**
 * Seguimiento de las publicaciones de las obras (M1.1): guarda el historial de publicaciones, calcula
 * el ritmo y la traducción en cada revisión, y dice qué obras sigue el Calendario y cuándo toca
 * comprobarlas. No hace peticiones propias: usa lo que ya trae cada revisión.
 */
class PublicationTracker(
    private val db: AppDatabase,
    private val prefs: suspend () -> TrackingPrefs,
) {
    private val dao get() = db.trackingDao()

    /** Qué obras tienen descarga automática (para no dejar de comprobarlas aunque no se sigan). */
    @Volatile var autoDownloadWorks: suspend () -> Set<String> = {
        runCatching { db.autoDownloadDao().all().mapTo(HashSet()) { it.workId } }.getOrDefault(emptySet())
    }

    suspend fun get(workId: String): WorkTrackingEntity? = dao.get(workId)

    fun observe(workId: String) = dao.observe(workId)

    fun observeAll() = dao.observeAll()

    /** Lo guardado de los catálogos públicos de una obra (MangaUpdates...). */
    fun observeCatalogs(workId: String) = db.externalMetaDao().observe(workId)

    /**
     * Cualquier cambio del seguimiento, de los catálogos guardados o de la vinculación y ficha de MyAnimeList (M4.1 §5:
     * tras una vinculación fiable el Calendario se rehace sin esperar a la siguiente revisión).
     */
    fun observeChanges(): kotlinx.coroutines.flow.Flow<Any> =
        kotlinx.coroutines.flow.combine(dao.observeAll(), db.externalMetaDao().observeAll(), db.workDao().observeMalStatuses()) { a, b, c -> Triple(a, b, c) }

    /**
     * Apunta las publicaciones de [chapters] (lista de la fuente activa) que aún no estaban. [baseline]:
     * primera revisión de la obra (lo que ya había no dice nada del ritmo si no tiene fecha).
     *
     * Las que ya estaban se corrigen con la fecha que da ahora la fuente activa si cambia su valor o su
     * precisión (revisión de la v1.0.89 §4: fechas guardadas desplazadas antes del modelo nuevo). Corregir
     * una fecha no avisa ni descarga nada. Las fechas tomadas de otra fuente vinculada no se tocan.
     * Devuelve cuántas fechas se corrigieron.
     */
    suspend fun recordReleases(
        workId: String,
        chapters: List<Chapter>,
        baseline: Boolean,
        previousLatest: Double?,
        now: Long = System.currentTimeMillis(),
        kind: DateKind = DateKind.AVAILABLE_ES,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Int {
        val keys = NarrativeKey.keys(chapters)
        if (keys.isEmpty()) return 0
        val byKey = chapters.filter { it.id in keys }.groupBy { keys.getValue(it.id) }
        val ids = byKey.keys.map { "$workId|$it" }
        val existing = ids.chunked(500).flatMap { dao.releasesByIds(it) }.associateBy { it.id }
        val fresh = ArrayList<ReleaseEntity>()
        val corrected = ArrayList<ReleaseEntity>()
        byKey.forEach { (key, list) ->
            val id = "$workId|$key"
            val date = earliest(list, zone)
            val known = existing[id]
            if (known != null) {
                if (known.dateSource != null || date == null) return@forEach
                val fixed = known.withDate(date, zone).copy(dateKind = known.dateKind ?: kind.name)
                if (fixed.publishedAt != known.publishedAt || fixed.datePrecision != known.datePrecision || fixed.publishedDate != known.publishedDate) {
                    corrected += fixed
                }
                return@forEach
            }
            val number = NarrativeKey.number(key) ?: list.first().numberValue
            fresh += ReleaseEntity(
                id = id,
                workId = workId,
                chapterKey = key,
                chapterNumber = number,
                publishedAt = null,
                detectedAt = now,
                // Ya estaban al empezar, o es un capítulo antiguo que llegó tarde: su detección no marca el ritmo.
                bulk = baseline || (number != null && previousLatest != null && number <= previousLatest),
                dateKind = date?.let { kind.name },
            ).withDate(date, zone)
        }
        if (fresh.isNotEmpty() || corrected.isNotEmpty()) dao.upsertReleases(fresh + corrected)
        return corrected.size
    }

    /**
     * Importación del historial (cierre de M1.1 §3): pone la fecha de otra fuente vinculada en español a
     * los capítulos ya apuntados que no la tienen (la fuente activa no la da). Solo capítulos de la
     * historia, en español; no crea capítulos nuevos, ni avisos, ni descargas. Devuelve cuántas fechas puso
     * y cuántas de las que ya había contradice (más de un día de diferencia).
     */
    suspend fun fillDates(workId: String, chapters: List<Chapter>, source: String, zone: ZoneId = ZoneId.systemDefault()): FillResult {
        val spanish = chapters.filter { it.language.lowercase().startsWith("es") }
        val keys = NarrativeKey.keys(spanish)
        if (keys.isEmpty()) return FillResult(0, 0, 0)
        val dates = spanish.filter { it.id in keys }.groupBy { keys.getValue(it.id) }
            .mapNotNull { (key, list) -> earliest(list, zone)?.let { key to it } }.toMap()
        val history = dao.releases(workId)
        val filled = history.filter { it.publishedAt == null }.mapNotNull { r ->
            dates[r.chapterKey]?.let { d -> r.withDate(d, zone).copy(dateKind = DateKind.ALT_AVAILABLE_ES.name, dateSource = source) }
        }
        val contradicting = history.count { r ->
            val mine = r.localDate(zone) ?: return@count false
            val theirs = dates[r.chapterKey]?.localDate(zone) ?: return@count false
            kotlin.math.abs(java.time.temporal.ChronoUnit.DAYS.between(mine, theirs)) > 1
        }
        if (filled.isNotEmpty()) dao.upsertReleases(filled)
        return FillResult(filled.size, dates.size, contradicting)
    }

    /** [filled]: fechas puestas; [offered]: capítulos con fecha en esa fuente; [contradicting]: fechas que no coinciden. */
    data class FillResult(val filled: Int, val offered: Int, val contradicting: Int)

    /** Fechas reales (de la fuente o de otra en español) de los últimos [days] días que sirven para el ritmo. */
    suspend fun datedReleases(workId: String, now: Long = System.currentTimeMillis(), days: Long = 180): Int {
        val history = dao.releases(workId)
        val retro = PublicationPattern.retroactive(history)
        return history.count { it.publishedAt != null && it.id !in retro && now - it.publishedAt <= days * 86_400_000L }
    }

    suspend fun markHistoryImported(workId: String, note: String, now: Long = System.currentTimeMillis()) =
        markHistory(workId, HistoryStatus.NO_PATTERN, note, now)

    /**
     * Cómo terminó la importación del historial (revisión de la v1.0.89 §7). Una importación incompleta
     * (alguna consulta falló) no se da por hecha: se reintenta al cabo de 1 h, 6 h y 24 h; tras
     * [HISTORY_MAX_ATTEMPTS] intentos se deja de reintentar sola (la búsqueda ampliada diaria y «Revisar
     * programación» siguen pudiendo completarla).
     */
    suspend fun markHistory(workId: String, status: HistoryStatus, note: String, now: Long = System.currentTimeMillis(), manual: Boolean = false) {
        val current = dao.get(workId) ?: WorkTrackingEntity(workId)
        val updated = if (status == HistoryStatus.INCOMPLETE) {
            val attempts = current.historyAttempts + 1
            if (attempts >= HISTORY_MAX_ATTEMPTS || (manual && current.historyImportedAt != null)) {
                current.copy(
                    historyImportedAt = current.historyImportedAt ?: now, historyStatus = status.name, historyAttempts = attempts,
                    historyRetryAt = null,
                    historyNote = note + if (attempts >= HISTORY_MAX_ATTEMPTS) " No se completó tras $attempts intentos." else "",
                )
            } else {
                current.copy(
                    historyStatus = status.name, historyAttempts = attempts, historyNote = note,
                    historyRetryAt = now + RETRY_HOURS[(attempts - 1).coerceIn(0, RETRY_HOURS.lastIndex)] * 3_600_000L,
                )
            }
        } else {
            current.copy(historyImportedAt = now, historyStatus = status.name, historyAttempts = 0, historyRetryAt = null, historyNote = note)
        }
        dao.upsert(listOf(updated))
    }

    /** Toca importar el historial: nunca se importó (o falló) y no hay que esperar a un reintento. */
    fun historyDue(row: WorkTrackingEntity?, now: Long = System.currentTimeMillis()): Boolean =
        row == null || (row.historyImportedAt == null && (row.historyRetryAt ?: 0L) <= now)

    /**
     * Toca una tanda de la búsqueda ampliada (revisión de la v1.0.89 §6): el historial ya se importó, no hay
     * programación manual ni un ritmo fiable, y la última tanda fue hace más de un día.
     */
    fun extendedDue(row: WorkTrackingEntity?, now: Long = System.currentTimeMillis()): Boolean {
        row ?: return false
        if (row.historyImportedAt == null || row.scheduleManual) return false
        if ((row.extendedAt ?: 0L) + EXTENDED_SPACING_MS > now) return false
        return !confident(Frequency.from(row.frequency), Confidence.from(row.confidence))
    }

    suspend fun markExtended(workId: String, now: Long = System.currentTimeMillis()) {
        val current = dao.get(workId) ?: WorkTrackingEntity(workId)
        dao.upsert(listOf(current.copy(extendedAt = now)))
    }

    /** Si las fechas guardadas ya dan un ritmo fiable (confianza media o alta; cuatro fechas no bastan solas). */
    suspend fun reliablePattern(workId: String, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): Boolean {
        val p = PublicationPattern.estimate(PublicationPattern.observations(dao.releases(workId)), now, zone)
        return confident(p.frequency, p.confidence)
    }

    /**
     * Las fechas de la obra se volvieron a leer con el modelo nuevo (revisión de la v1.0.89 §4). Las
     * antiguas que la fuente ya no da se revisan con lo que se sabe de ellas: si todas las de una misma
     * fuente están a medianoche exacta en UTC (al milisegundo), eran fechas sin hora y se conserva su día;
     * si no, quedan como fechas antiguas sin verificar (pesan menos en el ritmo).
     */
    suspend fun markDatesReviewed(workId: String, corrected: Int, now: Long = System.currentTimeMillis()) {
        val legacy = dao.releases(workId).filter { it.datePrecision == null && it.publishedAt != null }
        val recovered = legacy.groupBy { it.dateSource }.values
            .filter { group -> group.size >= 2 && group.all { it.publishedAt!! % 86_400_000L == 0L } }
            .flatten()
            .map { it.copy(datePrecision = com.mangamanhwa.app.data.DatePrecision.DATE.name, publishedDate = it.publishedAt!! / 86_400_000L) }
        if (recovered.isNotEmpty()) dao.upsertReleases(recovered)
        val current = dao.get(workId) ?: WorkTrackingEntity(workId)
        if (current.datesReviewedAt == null || corrected > 0 || recovered.isNotEmpty()) {
            dao.upsert(listOf(current.copy(datesReviewedAt = now)))
        }
    }

    /**
     * Guarda el día de la versión anterior de las obras que aún no lo tienen (no se pisa nada: ni lo que ya
     * hubiera ni lo puesto a mano). Devuelve cuántas obras lo recuperaron.
     */
    suspend fun recordPrevious(candidates: List<PreviousSchedule.Candidate>): Int {
        var n = 0
        candidates.groupBy { it.workId }.forEach { (workId, list) ->
            val c = list.first()
            val current = dao.get(workId) ?: WorkTrackingEntity(workId)
            if (current.prevFrequency != null) return@forEach
            dao.upsert(listOf(current.copy(prevFrequency = c.frequency.name, prevDays = DayBits.of(setOf(c.day)), prevAt = c.at ?: System.currentTimeMillis(), prevSource = c.source)))
            n++
        }
        return n
    }

    /** Si hay obras sin historial importado (tras actualizar Shiori): hace falta recuperar lo anterior. */
    suspend fun needsRecovery(library: List<LibraryEntity>): Boolean {
        val tracking = dao.all().associateBy { it.workId }
        return library.any { tracking[it.mangaId]?.historyImportedAt == null }
    }

    /** Si la obra aún no se ha calculado con el seguimiento nuevo (su día en la biblioteca sigue siendo el de antes). */
    suspend fun notRecomputed(workId: String): Boolean = dao.get(workId)?.computedAt == null

    /**
     * Obras que necesitan una revisión prioritaria (tras actualizar Shiori, o al pasar a seguirse): las que
     * se comprueban (seguidas o con descarga automática) y aún no tienen su historial importado.
     */
    suspend fun needsPriority(library: List<LibraryEntity>, today: LocalDate = LocalDate.now(), now: Long = System.currentTimeMillis()): List<LibraryEntity> =
        tracked(library.filter { it.sourceId != null }, today)
            .filter { it.inclusion.level != CheckLevel.NONE }
            .filter { w -> dao.get(w.workId).let { historyDue(it, now) || it?.datesReviewedAt == null } }
            .map { it.entry }

    /**
     * Recalcula el ritmo, la traducción y lo que dice la fuente tras revisar [workId] con [chapters]
     * (null = solo con el historial guardado, p. ej. al cambiar de zona horaria). Devuelve el ritmo.
     */
    suspend fun refresh(
        workId: String,
        chapters: List<Chapter>?,
        malChapters: Int?,
        pub: PubStatus,
        now: Instant = Instant.now(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): PatternResult {
        val current = dao.get(workId) ?: WorkTrackingEntity(workId)
        val stored = PatternResult(
            Frequency.from(current.frequency), DayBits.days(current.days), Confidence.from(current.confidence), Origin.from(current.scheduleOrigin),
            current.samples, current.scheduleReason ?: "", current.lastRelease?.let(Instant::ofEpochMilli),
        )
        val pattern = PublicationPattern.keepProven(stored, PublicationPattern.estimate(PublicationPattern.observations(dao.releases(workId)), now, zone), now)
        val (translation, detail) = if (chapters != null) {
            TranslationCheck.of(pub, Coverage.of(chapters), malChapters)
        } else {
            TranslationState.from(current.translation) to current.translationDetail
        }
        // Cambiar de zona horaria (un viaje) mueve los días de todas las obras: no es un cambio de la publicación.
        val zoneMoved = current.zone != null && current.zone != zone.id
        val change = if (zoneMoved) null else PublicationPattern.change(stored, pattern, now, zone)
        runCatching { noticesAfterRefresh(workId, current, stored, pattern, change, translation, detail, now.toEpochMilli()) }
        dao.upsert(
            listOf(
                current.copy(
                    frequency = pattern.frequency.name,
                    days = DayBits.of(pattern.days),
                    confidence = pattern.confidence.name,
                    scheduleOrigin = pattern.origin.name,
                    samples = pattern.samples,
                    scheduleReason = pattern.reason,
                    lastRelease = pattern.lastRelease?.toEpochMilli(),
                    computedAt = now.toEpochMilli(),
                    zone = zone.id,
                    translation = translation.name,
                    translationDetail = detail,
                    scheduleChange = change ?: current.scheduleChange,
                ),
            ),
        )
        return pattern
    }

    /**
     * M8 §2.3–2.4: avisos que salen de recalcular una obra. Un cambio de ritmo solo si es fiable (antes con días o
     * mensual y confianza media o alta; ahora con días y confianza alta) y no lo pusiste tú. La traducción
     * completa, solo si antes faltaban capítulos (no en la primera comprobación).
     */
    private suspend fun noticesAfterRefresh(
        workId: String,
        current: WorkTrackingEntity,
        before: PatternResult,
        after: PatternResult,
        change: String?,
        translation: TranslationState,
        detail: String?,
        now: Long,
    ) {
        val reliable = change != null && !current.scheduleManual && current.computedAt != null &&
            (before.confidence == Confidence.HIGH || before.confidence == Confidence.MEDIUM) &&
            after.confidence == Confidence.HIGH && (after.frequency.hasDays || after.frequency == Frequency.MONTHLY)
        val complete = current.translation == TranslationState.PENDING.name && translation == TranslationState.COMPLETE
        if (!reliable && !complete) return
        val title = db.libraryDao().get(workId)?.title ?: return
        com.mangamanhwa.app.data.notices.NoticeCenter(db).add(
            listOfNotNull(
                if (reliable) com.mangamanhwa.app.data.notices.NoticeCenter.schedule(workId, title, change!!, after.samples, now) else null,
                if (complete) com.mangamanhwa.app.data.notices.NoticeCenter.translationComplete(workId, title, detail ?: "", now) else null,
            ),
        )
    }

    /**
     * M8 §2.3: compara el estado editorial de cada obra de la Biblioteca con el último observado y apunta los avisos de
     * los cambios confirmados (regreso, temporada nueva, fin o cancelación). Sin peticiones y sin una consulta por
     * obra. La primera observación de una obra solo se apunta (no avisa): una actualización, una restauración o una
     * migración no provocan una avalancha. Devuelve cuántos avisos apuntó.
     */
    suspend fun observeEditorial(library: List<LibraryEntity>, now: Long = System.currentTimeMillis()): Int {
        val rows = dao.all()
        val byWork = rows.associateBy { it.workId }
        val mal = db.workDao().observeMalStatuses().first()
        val catalogs = runCatching { db.externalMetaDao().all() }.getOrDefault(emptyList())
        val resolved = resolutions(rows, mal, catalogs)
        val notices = ArrayList<com.mangamanhwa.app.data.notices.NoticeEntity>()
        val changed = ArrayList<Pair<String, String>>()
        for (entry in library) {
            val r = resolved[entry.mangaId] ?: continue
            val key = com.mangamanhwa.app.data.notices.NoticeCenter.pubKey(r.status, r.origin)
            val before = byWork[entry.mangaId]?.lastPub
            if (before == key) continue
            com.mangamanhwa.app.data.notices.NoticeCenter.editorial(entry.mangaId, entry.title, before, r.status, r.origin, now)?.let(notices::add)
            changed += entry.mangaId to key
        }
        // Los avisos antes que el estado visto: si Android cierra la app entre las dos escrituras, la próxima pasada
        // vuelve a avisar (el id lleva el día: no se duplica) en vez de perder el aviso.
        com.mangamanhwa.app.data.notices.NoticeCenter(db).add(notices)
        // Solo la columna lastPub: lo que se guardó en la fila mientras se calculaba (un silencio, una fecha, el
        // ritmo de una revisión) no se pisa con la copia leída al principio.
        if (changed.isNotEmpty()) db.withTransaction {
            dao.insertMissing(changed.filter { it.first !in byWork }.map { WorkTrackingEntity(it.first) })
            changed.forEach { (id, key) -> dao.setLastPub(id, key) }
        }
        return notices.size
    }

    /** Lo que dice la ficha de la fuente activa (MangaDex o la extensión) sobre la publicación. */
    suspend fun recordSourceStatus(workId: String, ref: String, status: String?, now: Long = System.currentTimeMillis()) {
        if (PubStatus.fromSource(status) == null) return
        val current = dao.get(workId) ?: WorkTrackingEntity(workId)
        val origin = if (ExtIds.isExt(ref)) Origin.SOURCE else Origin.MANGADEX
        dao.upsert(listOf(current.copy(sourceStatus = status, sourceOrigin = origin.name, sourceStatusAt = now)))
    }

    suspend fun setManualStatus(workId: String, status: PubStatus?, now: Long = System.currentTimeMillis()) {
        val current = dao.get(workId) ?: WorkTrackingEntity(workId)
        dao.upsert(listOf(current.copy(manualStatus = status?.name, manualStatusAt = status?.let { now })))
    }

    /** Programación a mano (null = volver a la detección automática). */
    suspend fun setManualSchedule(workId: String, frequency: Frequency?, days: Set<DayOfWeek> = emptySet(), reference: LocalDate? = null) {
        val current = dao.get(workId) ?: WorkTrackingEntity(workId)
        dao.upsert(
            listOf(
                if (frequency == null) {
                    current.copy(scheduleManual = false, manualFrequency = null, manualDays = 0, manualReference = null)
                } else {
                    current.copy(scheduleManual = true, manualFrequency = frequency.name, manualDays = DayBits.of(days), manualReference = reference?.toEpochDay())
                },
            ),
        )
    }

    /** M8: fecha de regreso anunciada (puesta a mano; null = quitarla). */
    suspend fun setReturnDate(workId: String, date: LocalDate?) {
        val current = dao.get(workId) ?: WorkTrackingEntity(workId)
        dao.upsert(listOf(current.copy(returnDate = date?.toEpochDay())))
    }

    /** M8 §2.7: excepción de avisos de la obra y silencio (null = la general / sin silenciar). */
    suspend fun setNoticePrefs(workId: String, mode: com.mangamanhwa.app.data.notices.WorkNoticeMode?, mutedUntil: Long?) {
        val current = dao.get(workId) ?: WorkTrackingEntity(workId)
        dao.upsert(listOf(current.copy(noticeMode = mode?.name, mutedUntil = mutedUntil)))
    }

    /** Lo encontrado en otra fuente vinculada (o nada: se borra). */
    suspend fun recordAlternative(workId: String, source: String?, chapter: Double?, now: Long = System.currentTimeMillis()) {
        val current = dao.get(workId) ?: WorkTrackingEntity(workId)
        dao.upsert(listOf(current.copy(altSource = source, altChapter = chapter, altCheckedAt = now)))
    }

    /** Estado de MyAnimeList (solo con la identidad confirmada: la referencia «mal:» de la obra). */
    suspend fun malMeta(workId: String): com.mangamanhwa.app.data.mal.MalMetaEntity? {
        val malId = db.workDao().refsOf(workId).firstOrNull { it.provider == com.mangamanhwa.app.data.works.Providers.MAL }
            ?.ref?.let(com.mangamanhwa.app.data.MalIds::parse) ?: return null
        return runCatching { db.malMetaDao().get(malId) }.getOrNull()
    }

    suspend fun pubStatus(workId: String): PubStatus {
        val t = dao.get(workId)
        val mal = PubStatus.fromMal(malMeta(workId)?.status)?.let { StatusClaim(Origin.MAL, it, Confidence.HIGH) }
        val catalogs = runCatching { db.externalMetaDao().of(workId) }.getOrDefault(emptyList()).mapNotNull { it.claim() }
        return PubStatusResolver.resolveAll(t?.manualStatus, listOfNotNull(mal) + catalogs, t?.sourceStatus, Origin.from(t?.sourceOrigin)).status
    }

    /**
     * M3 §8: el estado de publicación de todas las obras a la vez y al día (lo mismo que [pubStatus] para cada
     * una, sin una consulta por obra). Las que no aparecen no tienen nada guardado: [PubStatus.UNKNOWN].
     */
    fun observePubStatuses(): kotlinx.coroutines.flow.Flow<Map<String, PubStatus>> = kotlinx.coroutines.flow.combine(
        dao.observeAll(),
        db.workDao().observeMalStatuses(),
        db.externalMetaDao().observeAll(),
    ) { tracking, mal, catalogs -> pubStatuses(tracking, mal, catalogs) }

    /**
     * De MyAnimeList cuenta la primera referencia de la obra (como en [malMeta]); lo demás, igual que en
     * [pubStatus], salvo que una obra terminada solo según la extensión queda «por confirmar» (etiquetas y filtros).
     */
    internal fun pubStatuses(
        tracking: List<WorkTrackingEntity>,
        mal: List<com.mangamanhwa.app.data.works.MalStatusRow>,
        catalogs: List<com.mangamanhwa.app.data.meta.ExternalMetaEntity>,
    ): Map<String, PubStatus> = resolutions(tracking, mal, catalogs).mapValues { (_, r) ->
        // M4.1 §5: «terminada» sin un origen que lo confirme sale como en el Calendario y la ficha (por confirmar).
        if (r.status.ended && !TrackingPolicy.endConfirmed(r.origin)) PubStatus.UNKNOWN else r.status
    }

    /** El estado que manda de cada obra, con su procedencia (lo mismo que [pubStatus], de todas a la vez). */
    internal fun resolutions(
        tracking: List<WorkTrackingEntity>,
        mal: List<com.mangamanhwa.app.data.works.MalStatusRow>,
        catalogs: List<com.mangamanhwa.app.data.meta.ExternalMetaEntity>,
    ): Map<String, PubResolution> {
        val byWork = tracking.associateBy { it.workId }
        val malByWork = mal.groupBy { it.workId }.mapValues { (_, rows) ->
            rows.sortedWith(compareByDescending<com.mangamanhwa.app.data.works.MalStatusRow> { it.priority }.thenBy { it.addedAt }).first()
        }
        val claims = catalogs.groupBy { it.workId }.mapValues { (_, rows) -> rows.mapNotNull { it.claim() } }
        return (byWork.keys + malByWork.keys + claims.keys).associateWith { workId ->
            val t = byWork[workId]
            val malClaim = PubStatus.fromMal(malByWork[workId]?.status)?.let { StatusClaim(Origin.MAL, it, Confidence.HIGH) }
            PubStatusResolver.resolveAll(
                t?.manualStatus, listOfNotNull(malClaim) + claims[workId].orEmpty(), t?.sourceStatus, Origin.from(t?.sourceOrigin),
            )
        }
    }

    /**
     * Capítulos de la obra original: de MyAnimeList; si no lo da, de otro catálogo con la identidad
     * confirmada que la dé por terminada (para saber si la traducción está completa).
     */
    suspend fun originalChapters(workId: String): Int? =
        malMeta(workId)?.numChapters?.takeIf { it > 0 }
            ?: runCatching { db.externalMetaDao().of(workId) }.getOrDefault(emptyList())
                .filter { it.identity == Confidence.HIGH.name || it.identity == Confidence.MEDIUM.name }
                .firstNotNullOfOrNull { it.totalChapters?.takeIf { n -> n > 0 } }

    /** Todas las obras de la biblioteca tal como las ve el Calendario. */
    suspend fun tracked(library: List<LibraryEntity>, today: LocalDate): List<TrackedWork> {
        val prefs = prefs()
        val tracking = dao.all().associateBy { it.workId }
        val auto = autoDownloadWorks()
        val catalogs = runCatching { db.externalMetaDao().all() }.getOrDefault(emptyList()).groupBy { it.workId }
        return library.map { entry ->
            val meta = malMeta(entry.mangaId)
            TrackedWork.build(
                entry, tracking[entry.mangaId], meta?.status, meta?.fetchedAt, entry.mangaId in auto, prefs, today,
                catalogs[entry.mangaId].orEmpty().mapNotNull { it.claim() },
            )
        }
    }

    /** Las obras a las que les toca la revisión periódica ahora (agrupadas en la misma tarea de siempre). */
    suspend fun duePeriodic(library: List<LibraryEntity>, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): List<LibraryEntity> {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val prefs = prefs()
        val rows = dao.all().associateBy { it.workId }
        return tracked(library, today).filter { w ->
            val expectedToday = w.next == today
            val hours = TrackingPolicy.intervalHours(w.inclusion.level, expectedToday, prefs)
            // Sin historial importado (recién actualizado Shiori): toca ya, aunque se revisara antes de actualizar.
            // (Como mucho una vez por hora: si su fuente falla, no se insiste más.)
            (hours != null && rows[w.workId].let { historyDue(it, now) || it?.datesReviewedAt == null } && TrackingPolicy.due(w.entry.lastCheckedAt, 1, now)) ||
                TrackingPolicy.due(w.entry.lastCheckedAt, hours, now)
        }.map { it.entry }
    }

    /** Cuándo toca la siguiente comprobación periódica de una obra (para el diagnóstico); null = nunca. */
    fun nextCheck(work: TrackedWork, today: LocalDate, prefs: TrackingPrefs): Long? {
        val hours = TrackingPolicy.intervalHours(work.inclusion.level, work.next == today, prefs) ?: return null
        return if (work.entry.lastCheckedAt <= 0) System.currentTimeMillis() else work.entry.lastCheckedAt + hours * 3_600_000L
    }

    /** La zona horaria cambió desde el último cálculo: se rehacen los días con el historial (sin peticiones). */
    suspend fun recomputeIfZoneChanged(zone: ZoneId = ZoneId.systemDefault()): Int {
        val stale = dao.all().filter { it.zone != null && it.zone != zone.id }
        stale.forEach { t -> refresh(t.workId, null, null, pubStatus(t.workId), zone = zone) }
        return stale.size
    }

    /** Ritmo antiguo de la biblioteca (Inicio y la ficha lo siguen usando): coherente con el nuevo. */
    fun legacy(pattern: PatternResult, now: Instant): Pair<Int?, String> {
        val stale = pattern.lastRelease?.let { java.time.Duration.between(it, now).toDays() > 45 } ?: true
        val legacyPattern = when {
            stale && pattern.frequency != Frequency.UNKNOWN -> UpdatePattern.INACTIVE
            pattern.lastRelease == null -> UpdatePattern.INACTIVE
            pattern.frequency == Frequency.WEEKLY -> UpdatePattern.WEEKLY
            pattern.frequency == Frequency.BIWEEKLY -> UpdatePattern.BIWEEKLY
            else -> UpdatePattern.IRREGULAR
        }
        val day = pattern.days.singleOrNull()?.value?.takeIf { legacyPattern == UpdatePattern.WEEKLY || legacyPattern == UpdatePattern.BIWEEKLY }
        return day to legacyPattern.name
    }

    /**
     * Días (desde [from]) en que salió de verdad un capítulo de cada obra (revisión de la v1.0.89 §5): la
     * fecha de la fuente con su precisión o, si no la da, la detección de un capítulo nuevo. Una fecha
     * prevista nunca cuenta como publicación.
     */
    suspend fun releasedDays(from: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Map<String, Set<LocalDate>> {
        val since = from.atStartOfDay(zone).toInstant().toEpochMilli() - 2 * 86_400_000L
        return dao.releasesSince(since).mapNotNull { r ->
            val day = r.localDate(zone) ?: if (!r.bulk) Instant.ofEpochMilli(r.detectedAt).atZone(zone).toLocalDate() else null
            day?.takeIf { !it.isBefore(from) }?.let { r.workId to it }
        }.groupBy({ it.first }, { it.second }).mapValues { it.value.toSet() }
    }

    /** La publicación más reciente registrada de la obra (la de capítulo más alto). */
    suspend fun latestRelease(workId: String): ReleaseEntity? =
        dao.releases(workId).maxWithOrNull(compareBy<ReleaseEntity>({ it.chapterNumber ?: -1.0 }, { it.detectedAt }))

    suspend fun prune(now: Long = System.currentTimeMillis()) = dao.pruneReleases(now - 400L * 24 * 3_600_000)

    // ---- Copias de seguridad ----

    /** Solo lo que no se puede recalcular: correcciones y programaciones del usuario, y el historial. */
    suspend fun exportManual(): List<WorkTrackingEntity> = dao.all().filter { it.manualStatus != null || it.scheduleManual || it.returnDate != null || it.noticeMode != null || it.mutedUntil != null }
        .map {
            WorkTrackingEntity(
                it.workId, manualStatus = it.manualStatus, manualStatusAt = it.manualStatusAt, scheduleManual = it.scheduleManual,
                manualFrequency = it.manualFrequency, manualDays = it.manualDays, manualReference = it.manualReference,
                returnDate = it.returnDate, noticeMode = it.noticeMode, mutedUntil = it.mutedUntil,
            )
        }

    suspend fun exportReleases(): List<ReleaseEntity> = dao.allReleases()

    /** Restaura sin pisar lo del móvil: las correcciones que falten y el historial que falte. */
    suspend fun restore(manual: List<WorkTrackingEntity>, releases: List<ReleaseEntity>, ids: Map<String, String>): Int {
        var restored = 0
        manual.forEach { m ->
            val workId = ids[m.workId] ?: m.workId
            val current = dao.get(workId) ?: WorkTrackingEntity(workId)
            val merged = current.copy(
                manualStatus = current.manualStatus ?: m.manualStatus,
                manualStatusAt = current.manualStatusAt ?: m.manualStatusAt,
                scheduleManual = current.scheduleManual || m.scheduleManual,
                manualFrequency = if (current.scheduleManual) current.manualFrequency else m.manualFrequency,
                manualDays = if (current.scheduleManual) current.manualDays else m.manualDays,
                manualReference = if (current.scheduleManual) current.manualReference else m.manualReference,
                returnDate = current.returnDate ?: m.returnDate,
                noticeMode = current.noticeMode ?: m.noticeMode,
                mutedUntil = current.mutedUntil ?: m.mutedUntil,
            )
            if (merged != current) {
                dao.upsert(listOf(merged))
                restored++
            }
        }
        val mapped = releases.map { r ->
            val workId = ids[r.workId] ?: r.workId
            r.copy(id = "$workId|${r.chapterKey}", workId = workId)
        }
        val known = mapped.map { it.id }.chunked(500).flatMap { dao.knownReleases(it) }.toHashSet()
        dao.upsertReleases(mapped.filter { it.id !in known })
        return restored
    }

    companion object {
        /** Intentos automáticos de una importación del historial que falló, y las esperas entre ellos. */
        const val HISTORY_MAX_ATTEMPTS = 4
        private val RETRY_HOURS = longArrayOf(1, 6, 24)
        const val EXTENDED_SPACING_MS = 24 * 60 * 60 * 1000L

        /** Un ritmo con día (o mensual) y confianza media o alta. */
        fun confident(frequency: Frequency, confidence: Confidence): Boolean =
            (frequency.hasDays || frequency == Frequency.MONTHLY) && (confidence == Confidence.HIGH || confidence == Confidence.MEDIUM)

        /** La fecha más temprana de las versiones de un capítulo (la primera traducción que salió). */
        fun earliest(list: List<Chapter>, zone: ZoneId): com.mangamanhwa.app.data.PubDate? =
            list.mapNotNull { com.mangamanhwa.app.data.PubDates.parse(it.publishedAt) }.minByOrNull { it.toInstant(zone) }

        /** La fila con la fecha [date] (instante para ordenar, precisión y día civil si no tiene hora). */
        fun ReleaseEntity.withDate(date: com.mangamanhwa.app.data.PubDate?, zone: ZoneId): ReleaseEntity =
            if (date == null) {
                copy(publishedAt = null, datePrecision = null, publishedDate = null)
            } else {
                copy(
                    publishedAt = date.toInstant(zone).toEpochMilli(),
                    datePrecision = date.precision.name,
                    publishedDate = if (date.precision == com.mangamanhwa.app.data.DatePrecision.INSTANT) null else date.localDate(zone).toEpochDay(),
                )
            }

        /** Capítulos de la historia más altos de una lista (para comparar fuentes). */
        fun latestNarrative(chapters: List<Chapter>): Double? = ChapterClassifier.narrativeNumbers(chapters).maxOrNull()
    }
}
