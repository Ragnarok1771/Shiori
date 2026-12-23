package com.mangamanhwa.app.ui.notices

import kotlinx.coroutines.flow.first
import com.mangamanhwa.app.data.MangaRepository
import com.mangamanhwa.app.data.notices.NoticeEntity
import com.mangamanhwa.app.data.notices.NoticeKind

/**
 * M8 §2.11 y M8.1 §1.5–1.8: adónde lleva cada aviso. Capítulos: tocar el aviso abre la ficha (el aviso sigue pendiente
 * hasta que leas sus capítulos); «Leer» abre el primer capítulo aún sin leer que esté en tu fuente elegida (no se cambia
 * de fuente). Traducción completada, temporadas, regresos, finales y cambios de ritmo: la ficha. Fuente encontrada: la
 * ficha, donde se revisa y se elige. Objetivo: Biblioteca › Resumen › Objetivos, con el objetivo señalado. Lo que ya no
 * existe se explica, con una alternativa. Abrir un aviso que no es de capítulos lo marca como leído (no cambia el progreso).
 */
object NoticeTargets {
    sealed interface Target {
        data class Reader(val ref: String, val chapterId: String) : Target
        data class Detail(val workId: String, val note: String? = null) : Target
        data class Goals(val goalId: String?) : Target
        data class Unavailable(val why: String) : Target
    }

    /**
     * [read]: se pulsó «Leer». [fromHistory]: desde el historial (los capítulos pendientes de ese aviso); desde Android, los
     * que dice su aviso: todos los de la obra aún sin ver, en orden.
     */
    suspend fun resolve(repository: MangaRepository, notice: NoticeEntity, read: Boolean, fromHistory: Boolean = false): Target {
        if (!notice.hasChapters) repository.notices.markRead(listOf(notice.id))
        val test = com.mangamanhwa.app.data.notices.NoticeTest.isTest(notice)
        if (test && notice.kindOf == NoticeKind.GOAL && notice.goalId == null) return Target.Goals(null)
        if (notice.kindOf == NoticeKind.GOAL) {
            val exists = runCatching { repository.observeGoals().first().any { it.id == notice.goalId } }.getOrDefault(true)
            return if (exists) Target.Goals(notice.goalId) else Target.Unavailable("El objetivo «${notice.title}» ya no existe (se borró). Puedes crear otro en Biblioteca › Resumen › Objetivos.")
        }
        val workId = notice.workId ?: return Target.Unavailable("Este aviso no es de ninguna obra.")
        if (repository.libraryEntries().none { it.mangaId == workId }) {
            return Target.Unavailable("«${notice.title}» ya no está en tu biblioteca. Puedes buscarla de nuevo en Explorar.")
        }
        if (!read || !notice.hasChapters) return Target.Detail(workId)
        val pending = repository.notices.pendingKeys(listOf(notice))[notice.id].orEmpty()
        // M8.1 §1.11 y M9.1 §2.3: un aviso de prueba abre el primero de sus capítulos que aún no has vuelto a abrir (son
        // capítulos que ya abriste: no se cambia nada de ellos), o el último que abriste.
        if (test) {
            if (pending.isEmpty() && notice.chapterKeys.size > 1) return Target.Detail(workId, "Ya abriste los dos capítulos de esta prueba: se abre la ficha.")
            return (pending.firstOrNull()?.let { repository.openedChapter(workId, it) } ?: repository.lastOpened(workId))?.let { Target.Reader(it.first, it.second) }
                ?: Target.Detail(workId, "Para probar «Leer» abre antes algún capítulo de esta obra: se abre la ficha.")
        }
        // Desde Android, lo que dice su aviso: los ya avisados sin ver y los de este aviso (M9.1: nunca los de un aviso borrado
        // ni los que esperan por otro aviso).
        val keys = if (fromHistory) pending
        else repository.publications.shownWith(workId, com.mangamanhwa.app.data.notices.NoticeCenter.eventIds(notice).toHashSet()).map { it.chapterKey }.ifEmpty { pending }
        if (keys.isEmpty()) return Target.Detail(workId, "Ya leíste los capítulos de este aviso: se abre la ficha.")
        for (key in keys) {
            val chapter = runCatching { repository.noticeChapter(workId, key) }.getOrNull() ?: continue
            return Target.Reader(chapter.first, chapter.second)
        }
        val which = if (keys.size == 1) "El capítulo ${keys.single()} no está" else "Los capítulos ${keys.joinToString(", ")} no están"
        return Target.Detail(workId, "$which en tu fuente elegida (o no se pudo cargar sin conexión): se abre la ficha para elegir otro.")
    }
}
