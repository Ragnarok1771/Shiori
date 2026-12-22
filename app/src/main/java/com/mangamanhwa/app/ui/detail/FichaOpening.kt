package com.mangamanhwa.app.ui.detail

import com.mangamanhwa.app.ui.reader.FrameStats

/**
 * M4.3 §16 y M4.4 §11.4: cómo se abrió una ficha EN ESTE MÓVIL, por partes. Todo se cuenta desde que se tocó la obra (si se
 * sabe) o desde que se creó la ficha: modelo, primer fotograma, fin de la subida, datos, llegada de la lista (y de dónde),
 * cuánto esperó la lista a que acabara la subida, cuándo se vieron los capítulos, lo que tardaron las operaciones y los
 * fotogramas durante la subida y después (FrameMetrics de Android). Solo en memoria y sin títulos: «Información técnica» →
 * «Medición de apertura» para copiarlo; nada sale del móvil.
 */
class FichaOpening(
    /** Ya se había abierto en esta sesión (sus datos estaban en memoria). */
    val again: Boolean,
    private val startedAt: Long = System.nanoTime(),
    /** Cuándo se tocó la obra (la navegación justo antes), o null si no se sabe. */
    tappedAt: Long? = com.mangamanhwa.app.ui.components.NavGuard.lastNavigateAt.takeIf { it > 0 && startedAt - it in 0..1_000_000_000L },
) {
    private val origin0 = tappedAt ?: startedAt
    /** Del toque a la creación de la ficha (null si no se sabe cuándo se tocó). */
    val tapToModelMs: Long? = tappedAt?.let { (startedAt - it) / 1_000_000 }
    @Volatile var firstFrameMs: Long? = null
        private set
    @Volatile var transitionEndMs: Long? = null
        private set
    @Volatile var dataMs: Long? = null
        private set
    @Volatile var chaptersMs: Long? = null
        private set
    @Volatile var chapters: Int = 0
        private set
    @Volatile var origin: String? = null
        private set
    /** Lo que la lista, ya llegada, esperó a que terminara la subida (M4.4 §11.3). */
    @Volatile var waitedMs: Long? = null
        private set
    @Volatile var chaptersShownMs: Long? = null
        private set
    /** La ficha se abrió con la subida (desde una lista) y aún no ha terminado. */
    @Volatile var inTransition: Boolean = false
        private set
    private val ops = ArrayList<Pair<String, Long>>()
    /** M5 §2: tablas escritas mientras sube la ficha (cada escritura hace que la Biblioteca de debajo se recalcule). */
    private val writes = ArrayList<Pair<String, Long>>()
    /** Fotogramas durante la subida y en el resto de los [WINDOW_MS] primeros. */
    val transitionFrames = FrameStats(capacity = 120)
    val frames = FrameStats(capacity = 600)

    fun elapsed(): Long = (System.nanoTime() - origin0) / 1_000_000

    fun firstFrame() {
        if (firstFrameMs == null) firstFrameMs = elapsed()
    }

    fun transitionStarted() {
        if (transitionEndMs == null) inTransition = true
    }

    fun transitionEnded() {
        if (transitionEndMs == null) transitionEndMs = elapsed()
        inTransition = false
    }

    fun data() {
        if (dataMs == null) dataMs = elapsed()
    }

    fun chapters(count: Int, from: String) {
        if (chaptersMs != null) return
        chapters = count
        origin = from
        chaptersMs = elapsed()
    }

    fun waited(ms: Long) {
        if (waitedMs == null) waitedMs = ms
    }

    fun chaptersShown() {
        if (chaptersShownMs == null) chaptersShownMs = elapsed()
    }

    /** Cuánto tardó una operación de la apertura (las primeras [MAX_OPS]). */
    @Synchronized fun op(name: String, ms: Long) {
        if (ops.size < MAX_OPS) ops += name to ms
    }

    /** M5 §2: se escribieron [tables] (solo cuenta mientras sube). */
    @Synchronized fun wrote(tables: Set<String>) {
        if (!inTransition) return
        val at = elapsed()
        tables.forEach { if (writes.size < MAX_OPS) writes += it to at }
    }

    /** Los fotogramas solo cuentan durante la apertura. */
    fun measuring(): Boolean = elapsed() < WINDOW_MS

    @Synchronized fun describe(): String = buildString {
        fun ms(v: Long?) = v?.let { "$it ms" } ?: "—"
        fun d(v: Double?) = v?.let { "%.0f ms".format(java.util.Locale.ROOT, it) } ?: "—"
        fun frameText(f: FrameStats) = if (f.frames == 0L) "0" else
            "${f.frames} (con tirón ${f.janky}, muy lentos ${f.hitches}, P95 ${d(f.percentile(95))}, peor ${d(f.percentile(100))})"
        append(if (again) "otra vez en esta sesión" else "primera vez en esta sesión")
        append(if (tapToModelMs != null) " · desde el toque: modelo ${tapToModelMs} ms" else " · desde que se creó la ficha")
        append(" · primer fotograma ${ms(firstFrameMs)} · fin de la subida ${ms(transitionEndMs)}")
        append(" · datos ${ms(dataMs)} · lista ${ms(chaptersMs)}")
        if (chaptersMs != null) append(" ($chapters, $origin)")
        waitedMs?.let { append(" · esperó a la subida $it ms") }
        append(" · capítulos en pantalla ${ms(chaptersShownMs)}")
        if (ops.isNotEmpty()) append(" · operaciones: " + ops.joinToString(", ") { "${it.first} ${it.second} ms" })
        append(" · escrituras durante la subida: " + if (writes.isEmpty()) "ninguna" else writes.joinToString(", ") { "${it.first} a ${it.second} ms" })
        append(" · fotogramas en la subida ${frameText(transitionFrames)} · después ${frameText(frames)}")
    }

    companion object {
        const val WINDOW_MS = 2_000L
        private const val KEEP = 10
        private const val MAX_OPS = 8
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
                appendLine("Tiempos: desde que se toca la obra (o, si no se sabe, desde que se crea la ficha). «Esperó a la subida»: la lista ya estaba lista y se puso al terminar la animación, para no cortarla.")
                appendLine(
                    "Fotogramas: los ${WINDOW_MS / 1000} primeros segundos, separados en la subida y después. «Con tirón»: tarda más del doble de lo que dura un fotograma " +
                        "(más de 33 ms a 60 Hz); «muy lento»: más de 50 ms. El total no es una pérdida: con la pantalla quieta Android no dibuja fotogramas.",
                )
                recent.reversed().forEachIndexed { i, o -> appendLine("${i + 1}. ${o.describe()}") }
            }.trimEnd()
        }
    }
}
