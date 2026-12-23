package com.mangamanhwa.app.ui.notices

import kotlinx.coroutines.flow.first
import com.mangamanhwa.app.data.MangaRepository
import com.mangamanhwa.app.data.notices.NoticeEntity
import com.mangamanhwa.app.data.notices.NoticeKind

/**
 * M8 §2.11: adónde lleva cada aviso. Capítulos: «Leer» abre el capítulo (si sigue en la fuente activa) y tocar el aviso,
 * la ficha. Temporadas, regresos, finales y cambios de ritmo: la ficha (su sección Publicación dice estado y origen).
 * Fuente encontrada: la ficha, donde se revisa y se elige. Objetivo: Biblioteca › Resumen. Lo que ya no existe se
 * explica, con una alternativa. Abrir un aviso lo marca como leído (no cambia el progreso).
 */
object NoticeTargets {
    sealed interface Target {
        data class Reader(val ref: String, val chapterId: String) : Target
        data class Detail(val workId: String, val note: String? = null) : Target
        data object Goals : Target
        data class Unavailable(val why: String) : Target
    }

    suspend fun resolve(repository: MangaRepository, notice: NoticeEntity, read: Boolean): Target {
        repository.notices.markRead(listOf(notice.id))
        val kind = notice.kindOf
        if (kind == NoticeKind.GOAL) {
            val exists = runCatching { repository.observeGoals().first().any { it.id == notice.goalId } }.getOrDefault(true)
            return if (exists) Target.Goals else Target.Unavailable("El objetivo «${notice.title}» ya no existe (se borró). Puedes crear otro en Biblioteca › Resumen.")
        }
        val workId = notice.workId ?: return Target.Unavailable("Este aviso no es de ninguna obra.")
        if (repository.libraryEntries().none { it.mangaId == workId }) {
            return Target.Unavailable("«${notice.title}» ya no está en tu biblioteca. Puedes buscarla de nuevo en Explorar.")
        }
        if (read && kind?.chapters == true) {
            val first = notice.chapterKeys.firstOrNull()
            val chapter = first?.let { runCatching { repository.noticeChapter(workId, it) }.getOrNull() }
            return if (chapter != null) {
                Target.Reader(chapter.first, chapter.second)
            } else {
                Target.Detail(workId, "El capítulo ${first ?: ""} ya no está en la fuente activa (o aún no se ha cargado): se abre la ficha.")
            }
        }
        return Target.Detail(workId)
    }
}
