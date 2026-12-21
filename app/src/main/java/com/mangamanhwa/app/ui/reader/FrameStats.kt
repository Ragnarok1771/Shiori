package com.mangamanhwa.app.ui.reader

import kotlin.math.ceil

/**
 * Fluidez del lector medida en el propio móvil (Anexo I §3-4): la duración de cada fotograma dibujado
 * (la da Android con FrameMetrics) y, para cada uno, qué otro trabajo había a la vez. Sin Android, para
 * las pruebas. Guarda los últimos [capacity] fotogramas para los percentiles y cuenta todos los demás.
 */
class FrameStats(private val capacity: Int = 3_000) {
    /** Qué más pasaba mientras se dibujaba un fotograma. */
    data class Context(val visibleLoading: Boolean = false, val prefetching: Boolean = false, val downloading: Boolean = false)

    private val recent = DoubleArray(capacity)
    private var next = 0
    private var filled = 0
    var frames = 0L
        private set
    var janky = 0L
        private set
    var hitches = 0L
        private set
    private var jankyLoading = 0L
    private var jankyPrefetch = 0L
    private var jankyDownload = 0L

    /** Duración de un fotograma a la frecuencia de la pantalla (16,7 ms a 60 Hz; 8,3 ms a 120 Hz). */
    @Volatile var budgetMs: Double = 1000.0 / 60

    @Synchronized fun add(durationMs: Double, context: Context = Context()) {
        recent[next] = durationMs
        next = (next + 1) % capacity
        if (filled < capacity) filled++
        frames++
        // Con tirón: tardó más del doble de lo que dura un fotograma (el mismo criterio que JankStats).
        if (durationMs > budgetMs * JANK_FACTOR) {
            janky++
            if (context.visibleLoading) jankyLoading++
            if (context.prefetching) jankyPrefetch++
            if (context.downloading) jankyDownload++
        }
        if (durationMs >= HITCH_MS) hitches++
    }

    /** Percentil [p] (0-100) de los últimos fotogramas, en ms; null sin datos. */
    @Synchronized fun percentile(p: Int): Double? {
        if (filled == 0) return null
        val sorted = recent.copyOf(filled).also { it.sort() }
        val rank = ceil(p / 100.0 * filled).toInt().coerceIn(1, filled)
        return sorted[rank - 1]
    }

    @Synchronized fun clear() {
        next = 0; filled = 0; frames = 0; janky = 0; hitches = 0
        jankyLoading = 0; jankyPrefetch = 0; jankyDownload = 0
    }

    /** Texto para el diagnóstico (en español). */
    @Synchronized fun describe(): String = buildString {
        appendLine("Fluidez (fotogramas medidos en este móvil):")
        if (frames == 0L) {
            append("· Aún sin medir (se mide al desplazar).")
            return@buildString
        }
        fun ms(v: Double?) = v?.let { "%.1f ms".format(java.util.Locale.ROOT, it) } ?: "—"
        val hz = kotlin.math.round(1000.0 / budgetMs).toInt()
        appendLine("· Fotogramas: $frames (pantalla a $hz Hz)")
        appendLine("· Con tirón: $janky (${pct(janky, frames)}) · muy lentos (≥ ${HITCH_MS.toInt()} ms): $hitches")
        appendLine("· Duración P50 ${ms(percentile(50))} · P95 ${ms(percentile(95))} · P99 ${ms(percentile(99))}")
        append("· Tirones mientras: cargaba una página visible $jankyLoading · precargaba $jankyPrefetch · descargaba $jankyDownload")
    }

    private fun pct(part: Long, total: Long) = "%.1f %%".format(java.util.Locale.ROOT, part * 100.0 / total.coerceAtLeast(1))

    companion object {
        const val JANK_FACTOR = 2.0
        const val HITCH_MS = 50.0
    }
}

/**
 * Apunta en [frames] la duración de cada fotograma que dibuja Android (FrameMetrics, en un hilo aparte para no cargar el
 * de la pantalla) mientras esté en pantalla. [context] dice qué más pasaba; null = ese fotograma no se apunta.
 */
@androidx.compose.runtime.Composable
fun RecordFrames(frames: FrameStats, context: () -> FrameStats.Context? = { FrameStats.Context() }) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val current = androidx.compose.runtime.rememberUpdatedState(context)
    androidx.compose.runtime.DisposableEffect(ctx, frames) {
        var activity: android.content.Context? = ctx
        while (activity is android.content.ContextWrapper && activity !is android.app.Activity) activity = activity.baseContext
        val window = (activity as? android.app.Activity)?.window ?: return@DisposableEffect onDispose { }
        val thread = android.os.HandlerThread("shiori-frames").apply { start() }
        runCatching { window.decorView.display?.refreshRate }.getOrNull()?.takeIf { it >= 30f }?.let { frames.budgetMs = 1000.0 / it }
        val listener = android.view.Window.OnFrameMetricsAvailableListener { _, m, _ ->
            if (m.getMetric(android.view.FrameMetrics.FIRST_DRAW_FRAME) == 1L) return@OnFrameMetricsAvailableListener
            val what = current.value() ?: return@OnFrameMetricsAvailableListener
            // Desde Android 12 cada fotograma trae su plazo real (la pantalla puede cambiar de 60 a 120 Hz).
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                val deadline = m.getMetric(android.view.FrameMetrics.DEADLINE)
                if (deadline > 0) frames.budgetMs = deadline / 1_000_000.0
            }
            frames.add(m.getMetric(android.view.FrameMetrics.TOTAL_DURATION) / 1_000_000.0, what)
        }
        val attached = runCatching { window.addOnFrameMetricsAvailableListener(listener, android.os.Handler(thread.looper)) }.isSuccess
        onDispose {
            if (attached) runCatching { window.removeOnFrameMetricsAvailableListener(listener) }
            thread.quitSafely()
        }
    }
}
