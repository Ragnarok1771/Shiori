package com.mangamanhwa.app.ui.detail

import com.mangamanhwa.app.ui.reader.FrameStats

/**
 * M4.3 §16: cómo se abrió una ficha EN ESTE MÓVIL, por partes: cuándo se vieron los datos y la lista de capítulos (y de
 * dónde llegó), y los fotogramas de los primeros [WINDOW_MS] (FrameMetrics de Android). Solo en memoria y sin títulos:
 * se ve en «Información técnica» → «Medición de apertura» para copiarlo; nada sale del móvil.
 */
class FichaOpening(
    /** Ya se había abierto en esta sesión (sus datos estaban en memoria). */
    val again: Boolean,
    private val startedAt: Long = System.nanoTime(),
) {
    @Volatile var dataMs: Long? = null
        private set
    @Volatile var chaptersMs: Long? = null
        private set
    @Volatile var chapters: Int = 0
        private set
    @Volatile var origin: String? = null
        private set
    val frames = FrameStats(capacity = 600)

    fun elapsed(): Long = (System.nanoTime() - startedAt) / 1_000_000

    fun data() {
        if (dataMs == null) dataMs = elapsed()
    }

    fun chapters(count: Int, from: String) {
        if (chaptersMs != null) return
        chapters = count
        origin = from
        chaptersMs = elapsed()
    }

    /** Los fotogramas solo cuentan durante la apertura. */
    fun measuring(): Boolean = elapsed() < WINDOW_MS

    fun describe(): String = buildString {
        fun ms(v: Long?) = v?.let { "$it ms" } ?: "aún no"
        fun d(v: Double?) = v?.let { "%.0f ms".format(java.util.Locale.ROOT, it) } ?: "—"
        append(if (again) "otra vez en esta sesión" else "primera vez en esta sesión")
        append(" · datos ${ms(dataMs)} · capítulos ${ms(chaptersMs)}")
        if (chaptersMs != null) append(" ($chapters, $origin)")
        append(" · fotogramas ${frames.frames}")
        if (frames.frames > 0) {
            append(", con tirón ${frames.janky}, muy lentos ${frames.hitches}, P95 ${d(frames.percentile(95))}, peor ${d(frames.percentile(100))}")
        }
    }

    companion object {
        const val WINDOW_MS = 2_000L
        private const val KEEP = 10
        private val recent = ArrayDeque<FichaOpening>()

        fun started(opening: FichaOpening): FichaOpening = synchronized(recent) {
            recent.addLast(opening)
            while (recent.size > KEEP) recent.removeFirst()
            opening
        }

        /** Las últimas aperturas (la más reciente arriba), para copiarlas. */
        fun report(): String = synchronized(recent) {
            buildString {
                appendLine("Apertura de fichas (medida en este móvil; las últimas $KEEP como mucho, sin títulos)")
                appendLine("Datos y capítulos: desde que se toca la obra hasta que se ven. Fotogramas: los ${WINDOW_MS / 1000} primeros segundos; con tirón = más del doble de lo que dura un fotograma.")
                recent.reversed().forEachIndexed { i, o -> appendLine("${i + 1}. ${o.describe()}") }
            }.trimEnd()
        }
    }
}
