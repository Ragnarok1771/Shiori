package com.mangamanhwa.app.ui.reader

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.composed
import me.saket.telephoto.zoomable.DoubleClickToZoomListener
import me.saket.telephoto.zoomable.EnabledZoomGestures
import me.saket.telephoto.zoomable.ZoomableState
import kotlin.math.abs

/**
 * Zoom de lo que se ve en los modos de páginas (M3 §2-3): una página sola o un par de doble página.
 *
 * Cada página del visor tiene su propio estado de zoom (telephoto); aquí se registran para saber si la
 * que se ve está ampliada, cuánto, y si su imagen ya llega a un borde. Solo cuenta la que se ve: al pasar
 * de página, las demás vuelven a su tamaño, así que nunca hay dos zooms a la vez.
 */
@Stable
class PagedZoomState {
    private val states = mutableStateMapOf<Int, ZoomableState>()
    // Anchura de la imagen sin zoom, para decir cuántas veces se ha ampliado.
    private val baseWidth = HashMap<Int, Float>()

    /** La página (o el par) del visor que se ve, ya asentada. */
    var current by mutableIntStateOf(0)

    fun register(index: Int, state: ZoomableState) { states[index] = state }

    fun unregister(index: Int, state: ZoomableState) {
        if (states[index] === state) {
            states.remove(index)
            baseWidth.remove(index)
        }
    }

    private val visible: ZoomableState? get() = states[current]

    /** La que se ve está ampliada. */
    val zoomed: Boolean get() = (visible?.zoomFraction ?: 0f) > ZOOMED_FRACTION

    /** Cuántas veces se ha ampliado la que se ve (1 sin zoom), o null si aún no se sabe. */
    val scale: Float?
        get() {
            val state = visible ?: return null
            val width = state.transformedContentBounds.width
            if (width <= 0f) return null
            if ((state.zoomFraction ?: 0f) <= ZOOMED_FRACTION) {
                baseWidth[current] = width
                return 1f
            }
            val base = baseWidth[current] ?: return null
            return width / base
        }

    /**
     * Si la imagen ampliada ya no puede moverse más hacia ese lado. [toRight]: el dedo va hacia la
     * izquierda (se quiere ver lo que hay a la derecha). [viewport]: anchura de lo que se ve.
     */
    fun atEdge(toRight: Boolean, viewport: Float): Boolean {
        val bounds = visible?.transformedContentBounds ?: return true
        if (bounds.width <= 0f) return true
        return if (toRight) bounds.right <= viewport + EDGE_SLACK else bounds.left >= -EDGE_SLACK
    }

    /** Vuelve la que se ve a su tamaño, sin cambiar de página. */
    suspend fun reset() { visible?.resetZoom() }

    /** Al pasar de página: las demás vuelven a su tamaño (sin animación; no se ven). */
    suspend fun resetOthers() {
        states.filterKeys { it != current }.values.forEach { if ((it.zoomFraction ?: 0f) > 0f) it.resetZoom(withAnimation = false) }
    }

    companion object {
        private const val ZOOMED_FRACTION = 0.01f
        private const val EDGE_SLACK = 1.5f

        /** Lo que hay que deslizar, en proporción al ancho, para pasar de página con zoom. */
        const val SWIPE_FRACTION = 0.25f
    }
}

/**
 * Con zoom, pasar de página es un gesto aparte e intencionado (M3 §3): el paginador no se mueve y la
 * imagen se desplaza dentro de su espacio. Solo se pasa de página si un gesto nuevo, con un dedo y sobre
 * todo horizontal, empieza con la imagen ya en el borde hacia el que se desliza, no la mueve y recorre al
 * menos [PagedZoomState.SWIPE_FRACTION] del ancho. Llegar al borde a mitad de un gesto nunca pasa de página,
 * y con zoom un arrastre nunca cuenta como toque en el borde (que pasaría de página).
 *
 * [onSwipe] recibe `true` si el dedo fue hacia la izquierda.
 */
internal fun Modifier.zoomedPageSwipe(zoom: PagedZoomState, onSwipe: (towardsLeft: Boolean) -> Unit): Modifier =
    pointerInput(zoom) {
        awaitEachGesture {
            // Se observa después de que la imagen haya hecho lo suyo (Final), sin quitarle nada.
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
            if (!zoom.zoomed) return@awaitEachGesture
            val width = size.width.toFloat()
            // Lo que ya no se puede mover al empezar: la derecha de la imagen y su izquierda.
            val rightEdgeAtStart = zoom.atEdge(toRight = true, viewport = width)
            val leftEdgeAtStart = zoom.atEdge(toRight = false, viewport = width)
            var last: Offset = down.position
            var multi = false
            var dragging = false
            val slop = viewConfiguration.touchSlop
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Final)
                if (event.changes.size > 1) multi = true
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                last = change.position
                // Con zoom, un arrastre nunca es un toque: si la imagen ya está en el borde nadie usa el
                // movimiento, y al soltar contaría como tocar el borde de la pantalla (que pasa de página).
                // En el pase final, este nodo va antes que la imagen: así su detector de toques lo descarta.
                if (!dragging && (change.position - down.position).getDistance() > slop) dragging = true
                if (dragging) change.consume()
                if (!change.pressed) break
            }
            if (multi || !zoom.zoomed) return@awaitEachGesture
            val dx = last.x - down.position.x
            val dy = last.y - down.position.y
            if (abs(dx) < width * PagedZoomState.SWIPE_FRACTION || abs(dx) < abs(dy) * 1.5f) return@awaitEachGesture
            val towardsLeft = dx < 0
            // Dedo a la izquierda: se quería ver lo de la derecha, que ya estaba (y sigue) en el borde.
            val ok = if (towardsLeft) {
                rightEdgeAtStart && zoom.atEdge(toRight = true, viewport = width)
            } else {
                leftEdgeAtStart && zoom.atEdge(toRight = false, viewport = width)
            }
            if (ok) onSwipe(towardsLeft)
        }
    }


/**
 * M4 (complemento «eliminación del zoom mediante doble toque»): en las vistas de página (izquierda a
 * derecha, derecha a izquierda y doble página) solo se amplía pellizcando con dos dedos.
 *
 * - [gestures]: pellizcar y, con zoom, desplazar con un dedo; sin el «doble toque y arrastrar» (quick
 *   zoom) que la biblioteca de zoom trae activado. La biblioteca solo expone ese ajuste como interno, así
 *   que se construye con sus mismas banderas (pellizco = 1, desplazamiento = 4); `proguard-rules.pro`
 *   conserva lo necesario. Si algún día no se pudiera, queda el valor de siempre y [quickZoomRemoved] lo
 *   dice (hay una prueba que lo vigila).
 * - [noDoubleClick]: el doble toque no hace nada.
 * - El toque simple lo atiende [pageTap], que no espera a un posible segundo toque: los controles
 *   aparecen al instante (antes había que esperar ~300 ms por el doble toque).
 *
 * El lector vertical usa [VerticalZoomState], que ya era solo de pellizco.
 */
internal object PinchOnlyZoom {
    private const val PINCH = 1
    private const val PAN = 4

    val gestures: EnabledZoomGestures = runCatching {
        EnabledZoomGestures::class.java
            .getDeclaredMethod("box-impl", Int::class.javaPrimitiveType)
            .invoke(null, PINCH or PAN) as EnabledZoomGestures
    }.getOrElse { EnabledZoomGestures.ZoomAndPan }

    /** Si de verdad se quitó el «doble toque y arrastrar» (y se conservan pellizco y desplazamiento). */
    val quickZoomRemoved: Boolean get() = gestures != EnabledZoomGestures.ZoomAndPan && gestures.zoom && gestures.pan

    /** El doble toque no amplía ni reduce nada. */
    val noDoubleClick: DoubleClickToZoomListener = object : DoubleClickToZoomListener {
        override suspend fun onDoubleClick(state: me.saket.telephoto.zoomable.ZoomableState, centroid: Offset) = Unit
    }
}

/**
 * Toque simple sobre una página: avisa al soltar un único dedo que no se ha movido más que el umbral
 * del sistema. Se observa en el primer pase sin consumir nada, así que el zoom sigue recibiendo el
 * pellizco y el desplazamiento; un pellizco (dos dedos) o un arrastre nunca cuentan como toque (con
 * zoom, arrastrar hasta el borde no pasa de página, como en M3). No espera a un segundo toque: dos
 * toques rápidos son dos toques, nunca zoom.
 */
internal fun Modifier.pageTap(onTap: (Offset) -> Unit): Modifier = composed {
    val current by rememberUpdatedState(onTap)
    pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val slop = viewConfiguration.touchSlop
            var tap = true
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.changes.count { it.pressed } > 1 || event.changes.any { it.id != down.id && it.pressed }) tap = false
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if ((change.position - down.position).getDistance() > slop) tap = false
                if (!change.pressed) {
                    if (tap) current(change.position)
                    break
                }
            }
        }
    }
}
