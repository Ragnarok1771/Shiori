package com.mangamanhwa.app.data.stats

/**
 * M7.1 §1.2–1.3: tiempo de lectura del lector. Cada interacción (pasar página, deslizar, tocar, volver al lector) abre o
 * alarga un tramo; una pausa entre interacciones cuenta como mucho [maxIdle], contado desde la última interacción (antes
 * se contaba hacia el final de la pausa y una pausa de 23:58 a 00:10 caía entera en el día siguiente).
 *
 * La duración se mide con un reloj monotónico ([mono]: no salta si se cambia la hora, la zona o el horario de verano)
 * y la fecha del tramo con el reloj del teléfono ([wall]) tomado al empezarlo; los días los reparte [ActivityLog].
 * Solo guarda unos pocos números en memoria: llamarlo en cada fotograma no escribe nada.
 */
class ReadingTimer(
    private val mono: () -> Long,
    private val wall: () -> Long,
    private val maxIdle: Long = MAX_IDLE_MS,
) {
    private var startMono = 0L
    private var startWall = 0L
    /** Última interacción del tramo abierto; null = no hay tramo abierto. */
    private var lastMono: Long? = null
    private var workId: String? = null
    private val pending = ArrayList<ReadingSpan>()

    /** Una interacción con la obra [work]. */
    fun touch(work: String?) {
        val now = mono()
        val last = lastMono
        if (last != null && (now - last > maxIdle || (workId != null && work != workId))) close(minOf(now, last + maxIdle))
        if (lastMono == null) {
            startMono = now
            startWall = wall()
            workId = work
        } else if (workId == null) {
            workId = work // la obra se supo después de abrir el capítulo: es la misma lectura
        }
        lastMono = now
    }

    /** El lector deja de verse o se cierra: cierra el tramo hasta ahora, como mucho [maxIdle] tras la última interacción. */
    fun stop() {
        lastMono?.let { close(minOf(mono(), it + maxIdle)) }
    }

    /**
     * Guardado periódico: pasa a [take] lo contado hasta ahora sin cerrar el tramo ni contar la espera como una
     * interacción (el margen sigue contando desde la última). Si el margen ya se agotó, el tramo queda cerrado.
     */
    fun checkpoint() {
        val last = lastMono ?: return
        val now = mono()
        val upTo = minOf(now, last + maxIdle)
        if (upTo > startMono) {
            pending += ReadingSpan(workId, startWall, startWall + (upTo - startMono))
            startWall += upTo - startMono
            startMono = upTo
        }
        if (now >= last + maxIdle) lastMono = null
    }

    /** Tramos listos para guardar; se vacían al tomarlos, así que ninguno se guarda dos veces. */
    fun take(): List<ReadingSpan> = pending.toList().also { pending.clear() }

    private fun close(at: Long) {
        if (at > startMono) pending += ReadingSpan(workId, startWall, startWall + (at - startMono))
        lastMono = null
    }

    companion object {
        /** Margen máximo de una pausa sin tocar nada (decisión M7.1 §1.1: tres minutos). */
        const val MAX_IDLE_MS = 3 * 60_000L

        /** Cada cuánto se guarda lo contado mientras el lector se ve (lo que un cierre de golpe puede perder). */
        const val CHECKPOINT_MS = 60_000L
    }
}
