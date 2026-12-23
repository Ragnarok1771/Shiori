package com.mangamanhwa.app.data.update

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.mangamanhwa.app.MainActivity
import com.mangamanhwa.app.R
import com.mangamanhwa.app.data.notices.Delivery
import com.mangamanhwa.app.data.notices.DeliveryMode
import com.mangamanhwa.app.data.notices.NoticeCenter
import com.mangamanhwa.app.data.notices.NoticeEntity
import com.mangamanhwa.app.data.notices.NoticeKind
import com.mangamanhwa.app.data.notices.NoticePolicy
import com.mangamanhwa.app.data.notices.NoticePrefs
import com.mangamanhwa.app.data.notices.WorkNoticeMode
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.ZoneId

/**
 * El único repartidor de avisos (auditoría v1.0.74 §3, M1.1 §14 y M8 §2.4). En cada pasada:
 * 1. Los capítulos pendientes del [PublicationLog] pasan al historial ([NoticeCenter]) agrupados por obra y tipo
 *    (los de obras que el Calendario no sigue se marcan como no avisados, como antes).
 * 2. Cada aviso nuevo del historial (capítulos, cambios editoriales, fuentes, objetivos) sale ya en Android, espera
 *    (horas de silencio o resumen diario) o no sale (tipo desactivado, obra silenciada o sin permiso), con el motivo.
 * 3. Lo que esperaba y ya puede salir sale agrupado, quitando lo que ya no sirve (capítulos que leíste mientras).
 * Un cerrojo evita que dos pasadas a la vez avisen dos veces de lo mismo.
 */
object PublicationNotifier {
    const val CHANNEL_ID = "new-chapters"
    /** M8: cambios de estado, de programación y fuentes encontradas. */
    const val CHANNEL_NEWS = "publication-news"
    /** M8: recordatorios de objetivos. */
    const val CHANNEL_GOALS = "goal-reminders"
    private const val GROUP = "com.mangamanhwa.app.NEW_CHAPTERS"

    /** El resumen del grupo usa el número que antes tenía el aviso único. */
    const val SUMMARY_ID = 1
    /** M8.1 §1.9: resúmenes de los otros canales (el 2 es el de «Shiori se actualizó»). */
    const val SUMMARY_NEWS_ID = 3
    const val SUMMARY_GOALS_ID = 4

    /** M8 §2.11: el aviso que se tocó (la app decide adónde ir) y si se pulsó «Leer». */
    const val EXTRA_NOTICE = "shiori.aviso"
    const val EXTRA_READ = "shiori.aviso.leer"
    /** El aviso agrupado abre el centro de notificaciones. */
    const val EXTRA_OPEN_CENTER = "shiori.avisos"

    /** Una pasada de reparto a la vez; borrar avisos también lo toma (no sale un aviso recién borrado). */
    internal val lock = Mutex()

    /**
     * Muestra un aviso en Android. M9.1 §2.2: las pruebas lo sustituyen para simular que Android lo rechaza (permiso
     * retirado a mitad del envío), algo que el entorno de pruebas no hace por sí solo.
     */
    @Volatile internal var show: (Context, Int, android.app.Notification) -> Unit = ::notifyIfAllowed

    /** Sin el permiso, Android 13+ descarta el aviso sin decir nada: se trata como un rechazo, para que no conste como avisado. */
    private fun notifyIfAllowed(context: Context, id: Int, notification: android.app.Notification) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            throw SecurityException("Sin permiso de notificaciones")
        }
        NotificationManagerCompat.from(context).notify(id, notification)
    }
    private const val CENTER_REQUEST = 0x5A1D

    /** Número del aviso de una obra: estable, distinto del resumen y de otros avisos de la app. */
    fun idFor(workId: String): Int = 10_000 + (workId.hashCode() and 0x7fffffff) % 1_000_000

    private fun androidIdOf(n: NoticeEntity): Int = when {
        n.hasChapters && n.workId != null -> idFor(n.workId)
        else -> 2_000_000 + (n.id.hashCode() and 0x7fffffff) % 1_000_000
    }

    fun permitted(context: Context): Boolean =
        (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            NotificationManagerCompat.from(context).areNotificationsEnabled()

    /** El texto del aviso de Android de una obra con todos sus capítulos aún sin ver. */
    fun text(events: List<PublicationEventEntity>): String {
        val numbers = events.sortedBy { it.chapterNumber ?: Double.MAX_VALUE }.map { it.chapterKey }
        val main = when (numbers.size) {
            0 -> return ""
            1 -> "Capítulo ${numbers.single()} nuevo"
            else -> "Hay ${numbers.size} capítulos nuevos disponibles: ${NoticeCenter.list(numbers)}"
        }
        // Si no está en la fuente activa sino en otra vinculada, se dice dónde (no se cambia de fuente).
        val elsewhere = events.mapNotNull { it.foundIn }.distinct()
        return if (elsewhere.isEmpty()) main else "$main (en ${elsewhere.joinToString(", ")})"
    }

    /** Lo que el repartidor necesita saber de una obra. null = ya no está en la Biblioteca. */
    data class WorkInfo(
        /** Por qué el Calendario no la sigue (null = la sigue, o la sigue solo por su traducción pendiente). */
        val notFollowed: String? = null,
        val context: NoticeCenter.Companion.WorkContext = NoticeCenter.Companion.WorkContext(),
        val mode: WorkNoticeMode? = null,
        val mutedUntil: Long? = null,
    )

    /**
     * Compatibilidad con las llamadas de antes (y sus pruebas): [enabled] es «Avisar de capítulos nuevos».
     * Devuelve de cuántas obras salió un aviso de capítulos en Android en esta pasada.
     */
    suspend fun deliverPending(
        context: Context,
        log: PublicationLog,
        enabled: Boolean,
        notFollowed: suspend (workId: String) -> String? = { null },
    ): Int {
        val defaults = NoticePrefs()
        val prefs = if (enabled) defaults else defaults.copy(kinds = defaults.kinds - NoticeKind.CHAPTERS - NoticeKind.TRANSLATION)
        return deliver(context, log, NoticeCenter(log.database), prefs, info = { WorkInfo(notFollowed = notFollowed(it)) })
    }

    /**
     * La pasada completa (ver la descripción del objeto). [info]: de cada obra con capítulos pendientes. [relevant]:
     * si un aviso en espera aún sirve (además de los capítulos ya leídos, que se miran aquí).
     */
    suspend fun deliver(
        context: Context,
        log: PublicationLog,
        center: NoticeCenter,
        prefs: NoticePrefs,
        info: suspend (workId: String) -> WorkInfo?,
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): Int = lock.withLock {
        val dao = log.database.noticeDao()
        // M8.1 §1.4: capítulos en espera cuyo aviso ya no existe (borrado en la v1.0.229): no avisados, con el motivo.
        runCatching { center.repairOrphans() }
        // 1. Capítulos pendientes → historial (uno por obra y tipo), o no avisados si la obra no se sigue.
        val infos = HashMap<String, WorkInfo?>()
        // Si no se puede saber (error), se avisa: mejor un aviso de más que perder uno.
        suspend fun infoOf(workId: String) = infos.getOrPut(workId) { runCatching { info(workId) }.getOrElse { WorkInfo() } }
        // Escrituras agrupadas: una por tipo en toda la pasada, no una por obra.
        val added = ArrayList<NoticeEntity>()
        val queued = ArrayList<PublicationEventEntity>()
        for ((workId, events) in log.pending()) {
            val work = infoOf(workId)
            val reason = work?.notFollowed ?: if (work == null) "ya no está en tu biblioteca" else null
            if (reason != null) {
                log.markSkipped(events, PublicationLog.noteNotFollowed(reason))
                continue
            }
            added += NoticeCenter.chapters(workId, events.last().title, events, work!!.context, now)
            queued += events
        }
        center.add(added)
        // Ya están en el historial: el reparto de abajo decide su estado definitivo.
        log.markQueued(queued)
        // 2. Avisos nuevos: salen, esperan o no salen.
        val permitted = permitted(context)
        val postNow = ArrayList<NoticeEntity>()
        val waiting = ArrayList<String>()
        for (n in dao.fresh()) {
            val kind = n.kindOf ?: NoticeKind.CHAPTERS
            val work = n.workId?.let { infoOf(it) }
            val blocked = NoticePolicy.blockedReason(kind, prefs, work?.mode, work?.mutedUntil, now)
                ?: if (kind == NoticeKind.GOAL && NoticePolicy.quietNow(prefs, now, zone)) "Cae en las horas de silencio" else null
            when (val d = NoticePolicy.decide(kind, prefs, permitted, blocked, now, zone)) {
                NoticePolicy.Decision.PostNow -> postNow += n
                NoticePolicy.Decision.Wait -> waiting += n.id
                is NoticePolicy.Decision.Skip -> {
                    dao.setDelivery(listOf(n.id), Delivery.NOT_POSTED.name, null, d.reason)
                    if (kind.chapters) log.markSkippedIds(eventIds(n), d.reason)
                }
            }
        }
        waiting.chunked(500).forEach { dao.setDelivery(it, Delivery.WAITING.name, null, null) }
        // El lector no espera a este cerrojo: lo leído mientras se repartía no sale.
        val nowOut = useful(log, center, postNow, now)
        // 3. Lo que esperaba y ya puede salir (fuera del silencio; con resumen diario, a partir de su hora).
        val flushed = ArrayList<NoticeEntity>()
        if (!NoticePolicy.quietNow(prefs, now, zone)) {
            val slot = if (prefs.mode == DeliveryMode.DAILY) NoticePolicy.lastSlot(prefs.digestMinute, now, zone) else Long.MAX_VALUE
            val ready = ArrayList<NoticeEntity>()
            for (n in dao.waiting().filter { it.createdAt < slot }) {
                val kind = n.kindOf ?: NoticeKind.CHAPTERS
                val work = n.workId?.let { infoOf(it) }
                // Se decide otra vez: mientras esperaba pudiste silenciar la obra, apagar el tipo o quitar la obra.
                val reason = (if (n.workId != null && work == null) "La obra ya no está en tu biblioteca" else null)
                    ?: work?.notFollowed?.takeIf { n.hasChapters }?.let(PublicationLog::noteNotFollowed)
                    ?: NoticePolicy.blockedReason(kind, prefs, work?.mode, work?.mutedUntil, now)
                    ?: if (!permitted) NoticePolicy.NOTE_NO_PERMISSION else null
                if (reason != null) {
                    dao.setDelivery(listOf(n.id), Delivery.NOT_POSTED.name, null, reason)
                    if (kind.chapters) log.markSkippedIds(eventIds(n), reason)
                    continue
                }
                ready += n
            }
            flushed += useful(log, center, ready, now)
        }
        val grouped = prefs.mode == DeliveryMode.GROUPED && nowOut.size > 1
        val posted = post(context, log, nowOut, summaryOnly = grouped, now) + post(context, log, flushed, summaryOnly = flushed.size > 1, now)
        posted.filter { it.hasChapters }.mapNotNullTo(HashSet()) { it.workId }.size
    }

    /** Los eventos de capítulos de un aviso (su id es «obra|clave»: no hace falta consultarlos para cambiarles el estado). */
    private fun eventIds(n: NoticeEntity): List<String> = NoticeCenter.eventIds(n)

    /**
     * Un aviso de capítulos solo conserva los que aún no has visto (abrir la ficha no los quita; leerlos sí). Si ya no
     * queda ninguno, no sale. Una consulta para todos los avisos.
     */
    private suspend fun useful(log: PublicationLog, center: NoticeCenter, notices: List<NoticeEntity>, now: Long): List<NoticeEntity> {
        val ofChapters = notices.filter { it.hasChapters }
        if (ofChapters.isEmpty()) return notices
        val open = log.byIds(ofChapters.flatMap(::eventIds))
            .filter { it.state == PublicationLog.QUEUED || it.state == PublicationLog.PENDING }
            .associateBy { it.id }
        return notices.mapNotNull { n ->
            if (!n.hasChapters) n
            else trim(log, center, n, eventIds(n).mapNotNull(open::get).sortedBy { it.chapterNumber ?: Double.MAX_VALUE }, now)
        }
    }

    /** [n] con solo los capítulos [left]; null = ya no hace falta. */
    private suspend fun trim(log: PublicationLog, center: NoticeCenter, n: NoticeEntity, left: List<PublicationEventEntity>, now: Long): NoticeEntity? {
        val dao = log.database.noticeDao()
        if (left.isEmpty()) {
            dao.setDelivery(listOf(n.id), Delivery.OBSOLETE.name, now, "Ya lo leíste antes de que saliera el aviso")
            center.markRead(listOf(n.id), now)
            return null
        }
        val keys = left.map { it.chapterKey }
        if (keys == n.chapterKeys) return n
        val body = if (keys.size == 1) "Capítulo ${keys.single()} nuevo." else "Hay ${keys.size} capítulos nuevos disponibles: ${NoticeCenter.list(keys)}."
        dao.setChapters(n.id, keys.joinToString(","), body)
        return n.copy(chapters = keys.joinToString(","), body = body)
    }

    /**
     * Los muestra en Android y apunta cómo salieron. Devuelve los que salieron. M8.1 §1.9: cada canal (capítulos, cambios
     * de publicación, objetivos) tiene su grupo y su resumen, con su título: lo de un canal que silenciaste en Android no
     * aparece en el resumen de otro. [summaryOnly] (modo agrupado o lo que esperaba): un solo aviso por canal con todo.
     * M9.1 §2.2: cada aviso apunta lo que de verdad pasó: si Android rechaza su aviso (o el resumen que lo lleva, en el
     * modo agrupado) o su categoría está desactivada en Android, queda como no avisado con el motivo, nunca como avisado.
     */
    private suspend fun post(context: Context, log: PublicationLog, notices: List<NoticeEntity>, summaryOnly: Boolean, now: Long): List<NoticeEntity> {
        if (notices.isEmpty()) return emptyList()
        val dao = log.database.noticeDao()
        ensureChannels(context)
        val out = ArrayList<NoticeEntity>()
        // Dos avisos de la misma obra en una pasada (los que faltaban y los nuevos) comparten su aviso de Android: el
        // segundo dice también los capítulos del primero (aún no constan como avisados hasta el final).
        val onAndroid = HashMap<String, Set<String>>()
        suspend fun notPosted(list: List<NoticeEntity>, reason: String) {
            dao.setDelivery(list.map { it.id }, Delivery.NOT_POSTED.name, null, reason)
            log.markSkippedIds(list.filter { it.hasChapters }.flatMap(::eventIds), reason)
        }
        for ((channel, ofChannel) in notices.groupBy { channelOf(it.kindOf ?: NoticeKind.CHAPTERS) }) {
            // Android no muestra nada de una categoría desactivada (y no avisa del rechazo): no consta como avisado.
            channelBlocked(context, channel)?.let { notPosted(ofChannel, it); continue }
            val lines = ArrayList<String>()
            val shown = ArrayList<NoticeEntity>()
            for (n in ofChannel) {
                val kind = n.kindOf ?: NoticeKind.CHAPTERS
                val own = if (n.hasChapters && n.workId != null) onAndroid[n.workId].orEmpty() + eventIds(n) else emptySet()
                val body = if (n.hasChapters && n.workId != null && !summaryOnly) {
                    // El aviso de Android de una obra dice sus capítulos ya avisados sin ver y los de este aviso; nunca los
                    // que esperan por otro aviso (horas de silencio, resumen diario).
                    log.shownWith(n.workId, own).takeIf { it.isNotEmpty() }?.let(::text) ?: n.body
                } else {
                    n.body
                }
                if (!summaryOnly) {
                    val builder = NotificationCompat.Builder(context, channel)
                        .setSmallIcon(R.drawable.ic_notification)
                        .setContentTitle(n.title)
                        .setContentText(body)
                        .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                        .setSubText(kind.label)
                        .setGroup(groupOf(channel))
                        .setContentIntent(openIntent(context, n.id, read = false))
                        .setAutoCancel(true)
                    if (n.hasChapters) builder.addAction(0, "Leer", openIntent(context, n.id, read = true))
                    try {
                        show(context, androidIdOf(n), builder.build())
                    } catch (_: SecurityException) {
                        notPosted(listOf(n), PublicationLog.NOTE_SECURITY)
                        continue
                    }
                    n.workId?.takeIf { n.hasChapters }?.let { onAndroid[it] = own }
                }
                lines += "${n.title}: $body"
                shown += n
            }
            if (lines.isEmpty()) continue
            try {
                show(context, summaryIdOf(channel), summary(context, channel, lines, counted = summaryOnly))
            } catch (_: SecurityException) {
                // En el modo agrupado el resumen es el único aviso: si no sale, ninguno de los suyos salió. Si no, cada aviso
                // ya salió por separado (Android los agrupa igual).
                if (summaryOnly) { notPosted(shown, PublicationLog.NOTE_SECURITY); continue }
            }
            out += shown
        }
        if (out.isNotEmpty()) {
            out.map { it.id }.chunked(500).forEach { dao.setDelivery(it, Delivery.POSTED.name, now, null) }
            log.markDeliveredIds(out.filter { it.hasChapters }.flatMap(::eventIds), now)
        }
        return out
    }

    /** El resumen de un canal con [lines] («obra: texto»); [counted]: con cuántos lleva en el título (modo agrupado). */
    private fun summary(context: Context, channel: String, lines: List<String>, counted: Boolean): android.app.Notification =
        NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(if (counted) "${titleOf(channel)} (${lines.size})" else titleOf(channel))
            .setContentText(lines.joinToString(" · "))
            .setStyle(NotificationCompat.InboxStyle().also { style -> lines.take(6).forEach(style::addLine) })
            .setGroup(groupOf(channel))
            .setGroupSummary(true)
            .setContentIntent(centerIntent(context))
            .setAutoCancel(true)
            .build()

    /** Crea los canales (si ya existen, Android conserva lo que elegiste en ellos). */
    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        // Solo los que faltan: los que ya existen son de quien los configuró en Android.
        fun create(id: String, name: String, importance: Int) {
            if (manager.getNotificationChannel(id) == null) manager.createNotificationChannel(NotificationChannel(id, name, importance))
        }
        create(CHANNEL_ID, "Capítulos nuevos", NotificationManager.IMPORTANCE_DEFAULT)
        create(CHANNEL_NEWS, "Cambios de publicación y fuentes", NotificationManager.IMPORTANCE_DEFAULT)
        create(CHANNEL_GOALS, "Recordatorios de objetivos", NotificationManager.IMPORTANCE_LOW)
    }

    /** Número de Android de un aviso de prueba (nunca el de un aviso real). */
    fun testIdOf(noticeId: String) = 3_000_000 + (noticeId.hashCode() and 0x7fffffff) % 1_000_000
    const val TEST_SUMMARY_ID = 5
    private const val TEST_GROUP = "$GROUP.TEST"

    /**
     * M8.1 §1.11: muestra avisos de prueba con sus propios números y grupo (no sustituyen ni agrupan avisos reales), en el
     * canal de su tipo y con las mismas acciones. [grouped]: un solo aviso agrupado con todos. Devuelve si Android aceptó.
     */
    fun postTest(context: Context, notices: List<NoticeEntity>, grouped: Boolean): Boolean {
        if (notices.isEmpty()) return false
        ensureChannels(context)
        val channel = channelOf(notices.first().kindOf ?: NoticeKind.CHAPTERS)
        return try {
            if (!grouped) {
                for (n in notices) {
                    val builder = NotificationCompat.Builder(context, channelOf(n.kindOf ?: NoticeKind.CHAPTERS))
                        .setSmallIcon(R.drawable.ic_notification)
                        .setContentTitle(n.title)
                        .setContentText(n.body)
                        .setStyle(NotificationCompat.BigTextStyle().bigText(n.body))
                        .setSubText("Prueba")
                        .setContentIntent(openIntent(context, n.id, read = false))
                        .setAutoCancel(true)
                    if (n.hasChapters) builder.addAction(0, "Leer", openIntent(context, n.id, read = true))
                    show(context, testIdOf(n.id), builder.build())
                }
            } else {
                val lines = notices.map { "${it.title}: ${it.body}" }
                show(
                    context,
                    TEST_SUMMARY_ID,
                    NotificationCompat.Builder(context, channel)
                        .setSmallIcon(R.drawable.ic_notification)
                        .setContentTitle("[Prueba] ${titleOf(channel)} (${lines.size})")
                        .setContentText(lines.joinToString(" · "))
                        .setStyle(NotificationCompat.InboxStyle().also { style -> lines.take(6).forEach(style::addLine) })
                        .setGroup(TEST_GROUP)
                        .setGroupSummary(true)
                        .setContentIntent(centerIntent(context))
                        .setAutoCancel(true)
                        .build(),
                )
            }
            true
        } catch (_: SecurityException) {
            false
        }
    }

    /** Quita de Android los avisos de prueba [ids]. */
    fun cancelTest(context: Context, ids: List<String>) {
        val compat = NotificationManagerCompat.from(context)
        runCatching { ids.forEach { compat.cancel(testIdOf(it)) }; compat.cancel(TEST_SUMMARY_ID) }
    }

    /** Si Android deja mostrar el canal [channel] (null = sí; si no, el motivo). */
    fun channelBlocked(context: Context, channel: String): String? {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return null
        val c = manager.getNotificationChannel(channel) ?: return null
        return if (c.importance == NotificationManager.IMPORTANCE_NONE) "La categoría «${c.name}» está desactivada en los ajustes de Android de Shiori." else null
    }

    /** Grupo de Android de cada canal (los avisos de un canal no se agrupan con los de otro). */
    private fun groupOf(channel: String) = if (channel == CHANNEL_ID) GROUP else "$GROUP.$channel"

    /** El resumen de capítulos conserva el número de siempre; los otros canales tienen el suyo. */
    fun summaryIdOf(channel: String) = when (channel) {
        CHANNEL_ID -> SUMMARY_ID
        CHANNEL_NEWS -> SUMMARY_NEWS_ID
        else -> SUMMARY_GOALS_ID
    }

    private fun titleOf(channel: String) = when (channel) {
        CHANNEL_ID -> "Capítulos nuevos"
        CHANNEL_NEWS -> "Cambios de publicación"
        else -> "Recordatorios de objetivos"
    }

    fun channelOf(kind: NoticeKind) = when {
        kind.chapters -> CHANNEL_ID
        kind == NoticeKind.GOAL -> CHANNEL_GOALS
        else -> CHANNEL_NEWS
    }

    private fun openIntent(context: Context, noticeId: String, read: Boolean): PendingIntent = PendingIntent.getActivity(
        context,
        noticeId.hashCode() * 2 + if (read) 1 else 0,
        Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(EXTRA_NOTICE, noticeId)
            .putExtra(EXTRA_READ, read),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun centerIntent(context: Context): PendingIntent = PendingIntent.getActivity(
        // Su propio número: con el 0 compartiría el PendingIntent del aviso «Shiori se actualizó» (mismos extras no cuentan).
        context, CENTER_REQUEST,
        Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(EXTRA_OPEN_CENTER, true),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Quita el aviso de Android de capítulos de la obra (el del historial se queda). */
    fun cancel(context: Context, workId: String) {
        runCatching { NotificationManagerCompat.from(context).cancel(idFor(workId)) }
    }

    /**
     * M8.1 §1.1: leíste un capítulo de [workId] (o M9.1: se borró su aviso). Si su aviso de Android sigue a la vista, dice
     * solo los capítulos avisados que aún no has leído, o se quita si ya no queda ninguno (no vuelve a mostrar uno que
     * hubieras descartado). Los resúmenes a la vista dicen solo lo que sigue sin leer, o se quitan.
     */
    suspend fun refresh(context: Context, log: PublicationLog, workId: String, summaries: Boolean = true) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val active = runCatching { manager.activeNotifications.toList() }.getOrDefault(emptyList())
        val shown = active.firstOrNull { it.id == idFor(workId) }
        if (shown != null) {
            val left = log.unseen(workId)
            // Sin capítulos por leer, o sin un aviso de capítulos sin leer al que lleve (se borró), se quita.
            val target = log.database.noticeDao().chapterNotices(workId).filter { it.readAt == null }.maxByOrNull { it.createdAt }
            if (left.isEmpty() || target == null) cancel(context, workId)
            else {
                val body = text(left)
                // Tocarlo y «Leer» llevan al aviso que queda (el que apuntaba pudo borrarse).
                val updated = NotificationCompat.Builder(context, shown.notification).setContentText(body)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(body)).setOnlyAlertOnce(true)
                    .setContentIntent(openIntent(context, target.id, read = false))
                    .clearActions().addAction(0, "Leer", openIntent(context, target.id, read = true)).build()
                try { show(context, idFor(workId), updated) } catch (_: SecurityException) {}
            }
        }
        // M9.1 §2.3: el aviso de prueba de esta obra a la vista dice lo que queda por abrir, o se quita.
        val activeIds = active.map { it.id }.toSet()
        for (n in log.database.noticeDao().unreadTests(workId).filter { testIdOf(it.id) in activeIds } +
            log.database.noticeDao().chapterTestsRead(workId).filter { testIdOf(it.id) in activeIds }) {
            val left = com.mangamanhwa.app.data.notices.NoticeCenter(log.database).pendingKeys(listOf(n))[n.id].orEmpty()
            if (n.readAt != null || left.isEmpty()) runCatching { NotificationManagerCompat.from(context).cancel(testIdOf(n.id)) }
            else if (left != n.chapterKeys) {
                val body = "Queda el capítulo ${left.joinToString(", ")}. Es una prueba: ábrelo y el aviso se quita."
                val shownTest = active.first { it.id == testIdOf(n.id) }
                val updated = NotificationCompat.Builder(context, shownTest.notification).setContentText(body)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(body)).setOnlyAlertOnce(true).build()
                try { show(context, testIdOf(n.id), updated) } catch (_: SecurityException) {}
            }
        }
        if (summaries) refreshSummaries(context, log, activeIds)
    }

    /**
     * M9.1 §2.1: tras borrar avisos del historial, lo que se ve en Android: el aviso de cada obra dice lo que queda o se
     * quita, los demás avisos borrados se quitan y los resúmenes se rehacen sin ellos. Los demás avisos no se tocan.
     */
    suspend fun afterDelete(context: Context, log: PublicationLog, gone: List<NoticeEntity>) {
        val (tests, real) = gone.partition { it.id.startsWith(com.mangamanhwa.app.data.notices.NoticeTest.PREFIX) }
        if (tests.isNotEmpty()) cancelTest(context, tests.map { it.id })
        // Una prueba programada borrada antes de su hora: su trabajo ya no tiene nada que mostrar.
        if (tests.any { it.delivery == com.mangamanhwa.app.data.notices.Delivery.WAITING.name }) {
            com.mangamanhwa.app.data.notices.NoticeTest.cancelIfNoneWaiting(context, log.database.noticeDao())
        }
        val compat = NotificationManagerCompat.from(context)
        real.filter { !it.hasChapters || it.workId == null }.forEach { runCatching { compat.cancel(androidIdOf(it)) } }
        real.filter { it.hasChapters }.mapNotNull { it.workId }.distinct().forEach { refresh(context, log, it, summaries = false) }
        // Un solo resumen al final: Android descarta las actualizaciones muy seguidas de un mismo aviso.
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        refreshSummaries(context, log, runCatching { manager.activeNotifications.map { it.id }.toSet() }.getOrDefault(emptySet()))
    }

    /** Rehace los resúmenes a la vista ([active]: los números que hay en Android) con lo que sigue sin leer, o los quita. */
    private suspend fun refreshSummaries(context: Context, log: PublicationLog, active: Set<Int>) {
        val channels = listOf(CHANNEL_ID, CHANNEL_NEWS, CHANNEL_GOALS).filter { summaryIdOf(it) in active }
        if (channels.isEmpty()) return
        val open = log.database.noticeDao().unreadPosted().groupBy { channelOf(it.kindOf ?: NoticeKind.CHAPTERS) }
        for (channel in channels) {
            val lines = open[channel].orEmpty().map { "${it.title}: ${it.body}" }
            if (lines.isEmpty()) runCatching { NotificationManagerCompat.from(context).cancel(summaryIdOf(channel)) }
            else {
                val updated = NotificationCompat.Builder(context, summary(context, channel, lines, counted = lines.size > 1)).setOnlyAlertOnce(true).build()
                try { show(context, summaryIdOf(channel), updated) } catch (_: SecurityException) {}
            }
        }
    }
}
