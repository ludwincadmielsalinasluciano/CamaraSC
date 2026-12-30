package com.camarasc.studio.domain

import com.camarasc.contracts.EngineStatus
import com.camarasc.contracts.ViewSettings

/** Con menos que esto fuera de la vista no hay nada que mover. */
private const val WHOLE = 0.995f

/**
 * Mueve la imagen junto con la mano: [right] y [down] son cuánto se arrastró, en fracciones de lo que se ve. Solo se
 * mueve hacia donde sobra imagen, ya sea por el acercamiento o por llenar la pantalla.
 */
fun ViewSettings.movedBy(
    right: Float,
    down: Float,
    engine: EngineStatus?,
): ViewSettings {
    if (engine == null) return this
    // Con el espejo, lo que se ve a la izquierda es lo que en la imagen está a la derecha.
    val across = if (mirror) -right else right
    return copy(panX = panX.movedBy(across, engine.visibleX), panY = panY.movedBy(down, engine.visibleY))
}

private fun Float.movedBy(
    drag: Float,
    visible: Float,
): Float = if (visible > WHOLE) this else (this - drag * 2 * visible / (1 - visible)).coerceIn(-1f, 1f)
