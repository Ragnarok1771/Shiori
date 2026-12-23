package com.mangamanhwa.app.ui.components

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination
import androidx.navigation.NavController

/**
 * Navegación rápida (auditoría v1.0.62 §10): al cambiar de pestaña, la pantalla anterior sigue
 * dibujándose un momento mientras se desvanece y podía recibir el toque, de modo que se abría una
 * obra de la pantalla que se estaba dejando. Solo la pantalla activa navega; las demás ignoran el
 * toque. No hay esperas: la pantalla nueva es la activa desde el primer instante.
 */
object NavGuard {
    /** [entry] es la pantalla activa (la de arriba de la pila). */
    fun isActive(controller: NavController, entry: NavBackStackEntry): Boolean =
        controller.currentBackStackEntry?.id == entry.id

    /** Navega a [route] solo si el toque viene de la pantalla activa. */
    /** M4.4 §11.3: la pantalla aún está entrando o saliendo (su animación de navegación no ha terminado). */
    fun androidx.compose.animation.AnimatedVisibilityScope.moving(): Boolean = transition.currentState != transition.targetState

    /** M4.4 §11.4: cuándo se pidió la última navegación (la medición de la apertura de fichas parte de ahí). */
    @Volatile var lastNavigateAt: Long = 0
        private set

    fun navigate(controller: NavController, from: NavBackStackEntry, route: Any): Boolean {
        if (!isActive(controller, from)) return false
        lastNavigateAt = System.nanoTime()
        controller.navigate(route)
        return true
    }

    /** Vuelve atrás solo desde la pantalla activa (un segundo toque en "atrás" no cierra otra). */
    fun back(controller: NavController, from: NavBackStackEntry): Boolean =
        isActive(controller, from) && controller.popBackStack()

    // Fundidos cortos (antes, los de por defecto: 700 ms con las dos pantallas encima).
    private const val ENTER_MS = 180
    private const val EXIT_MS = 90

    /**
     * Al cerrar una pantalla (la ficha, sobre todo) con «atrás», el botón o el gesto (M4, complemento
     * «velocidad de cierre de las fichas»). La pantalla que se cierra se desvanece en [POP_EXIT_MS] y la
     * anterior aparece en [POP_ENTER_MS]: el cierre entero dura unos 150 ms. La anterior responde desde
     * el primer instante (ver [isActive]).
     */
    const val POP_ENTER_MS = 110
    const val POP_EXIT_MS = 90

    /** M9: animaciones elegidas en Apariencia (se leen en cada navegación). El lector no las usa. */
    @Volatile var motion: com.mangamanhwa.app.data.Motion = com.mangamanhwa.app.data.Motion.NORMAL
    @Volatile var fichaTransition: com.mangamanhwa.app.data.FichaTransition = com.mangamanhwa.app.data.FichaTransition.SLIDE

    /** La duración según [motion]: reducidas, a la mitad; sin decorativas, nada. */
    fun ms(normal: Int): Int = when (motion) {
        com.mangamanhwa.app.data.Motion.NORMAL -> normal
        com.mangamanhwa.app.data.Motion.REDUCED -> normal / 2
        com.mangamanhwa.app.data.Motion.NONE -> 0
    }

    private fun fadeInFor(normal: Int) = if (ms(normal) == 0) EnterTransition.None else fadeIn(tween(ms(normal)))
    private fun fadeOutFor(normal: Int) = if (ms(normal) == 0) ExitTransition.None else fadeOut(tween(ms(normal)))

    val enter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = { fadeInFor(ENTER_MS) }
    val exit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = { fadeOutFor(EXIT_MS) }
    val popEnter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = { fadeInFor(POP_ENTER_MS) }
    val popExit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = { fadeOutFor(POP_EXIT_MS) }

    /**
     * El gesto de «atrás» de Android 14+ (atrás predictivo, activo por defecto con Android 16 y la versión
     * de SDK de Shiori). Sin indicarlo, la navegación usaba el suyo: la ficha se encogía hasta el 70 % con
     * un muelle y la anterior aparecía con otro, unos 0,5 s (medido en `FichaCloseM4Test`). Ahora es el
     * mismo fundido corto que con el botón, sin encoger, y mientras se arrastra el dedo sigue al gesto.
     * [Int] es el borde desde el que empieza el gesto (no cambia nada).
     */
    val predictivePopEnter: AnimatedContentTransitionScope<NavBackStackEntry>.(Int) -> EnterTransition = { popEnter() }
    val predictivePopExit: AnimatedContentTransitionScope<NavBackStackEntry>.(Int) -> ExitTransition = { popExit() }

    /** Subida de la ficha (desacelera al llegar) y bajada al cerrarla (sin pausa al final). M4.2 §6: 150–180 y 120–160 ms. */
    const val SHEET_OPEN_MS = 160
    const val SHEET_CLOSE_MS = 140

    /** Fundido secundario y discreto: la ficha nunca llega a transparentarse del todo. */
    private const val SHEET_ALPHA = 0.6f

    /**
     * M4.1 §8: la ficha de una obra abierta desde una lista ([isOrigin]: Inicio, Biblioteca con Colecciones e
     * Historial, Explorar, Calendario y Descargas) sube desde abajo, sin escala, y al cerrarla (botón, «atrás» o
     * gesto, que la arrastra) baja. La lista se queda quieta debajo, con su posición, búsqueda, filtros y pestaña.
     * Las demás navegaciones siguen con los fundidos cortos de arriba.
     */
    class SheetMotion(
        private val isSheet: (NavDestination) -> Boolean,
        private val isOrigin: (NavDestination) -> Boolean,
    ) {
        private fun AnimatedContentTransitionScope<NavBackStackEntry>.opening() =
            isSheet(targetState.destination) && isOrigin(initialState.destination)

        private fun AnimatedContentTransitionScope<NavBackStackEntry>.closing() =
            isSheet(initialState.destination) && isOrigin(targetState.destination)

        /** M9: la transición de la ficha elegida (de serie, la subida de siempre). */
        private fun sheet(): com.mangamanhwa.app.data.FichaTransition =
            if (ms(SHEET_OPEN_MS) == 0) com.mangamanhwa.app.data.FichaTransition.NONE else fichaTransition

        val enter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
            if (opening()) {
                when (sheet()) {
                    com.mangamanhwa.app.data.FichaTransition.SLIDE ->
                        slideInVertically(tween(ms(SHEET_OPEN_MS), easing = LinearOutSlowInEasing)) { it } +
                            fadeIn(tween(ms(SHEET_OPEN_MS)), initialAlpha = SHEET_ALPHA)
                    com.mangamanhwa.app.data.FichaTransition.FADE -> fadeIn(tween(ms(SHEET_OPEN_MS)))
                    com.mangamanhwa.app.data.FichaTransition.NONE -> EnterTransition.None
                }
            } else NavGuard.enter(this)
        }
        val exit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
            if (opening()) ExitTransition.KeepUntilTransitionsFinished else NavGuard.exit(this)
        }
        val popEnter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
            if (closing()) EnterTransition.None else NavGuard.popEnter(this)
        }
        val popExit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
            if (closing()) {
                when (sheet()) {
                    com.mangamanhwa.app.data.FichaTransition.SLIDE ->
                        slideOutVertically(tween(ms(SHEET_CLOSE_MS), easing = FastOutLinearInEasing)) { it } +
                            fadeOut(tween(ms(SHEET_CLOSE_MS)), targetAlpha = SHEET_ALPHA)
                    com.mangamanhwa.app.data.FichaTransition.FADE -> fadeOut(tween(ms(SHEET_CLOSE_MS)))
                    com.mangamanhwa.app.data.FichaTransition.NONE -> ExitTransition.None
                }
            } else NavGuard.popExit(this)
        }
        val predictivePopEnter: AnimatedContentTransitionScope<NavBackStackEntry>.(Int) -> EnterTransition = { popEnter() }
        val predictivePopExit: AnimatedContentTransitionScope<NavBackStackEntry>.(Int) -> ExitTransition = { popExit() }
    }
}
