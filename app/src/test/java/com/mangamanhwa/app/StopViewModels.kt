package com.mangamanhwa.app

import android.os.Looper
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.job
import org.robolectric.Shadows.shadowOf

/**
 * Para antes de cerrar la base de datos de una prueba: sin esto, un ViewModel que nunca se limpia sigue leyendo en
 * segundo plano (la Biblioteca prepara sus tarjetas fuera del hilo de la pantalla) y el error de «base cerrada» sale
 * en otra prueba posterior.
 */
fun stopViewModels(vms: List<ViewModel>) {
    val jobs = vms.map { it.viewModelScope.coroutineContext.job }
    jobs.forEach { it.cancel() }
    val until = System.currentTimeMillis() + 5_000
    while (jobs.any { !it.isCompleted } && System.currentTimeMillis() < until) {
        shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(10)
    }
}
