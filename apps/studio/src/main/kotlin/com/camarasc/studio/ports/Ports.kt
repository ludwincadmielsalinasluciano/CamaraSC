package com.camarasc.studio.ports

import com.camarasc.contracts.AppState
import com.camarasc.contracts.ControlMessage

/** Una imagen BGRA lista para dibujar. */
class PreviewFrame(
    val width: Int,
    val height: Int,
    val pixels: ByteArray,
)

interface PreviewSource : AutoCloseable {
    /** Espera hasta [timeoutMs] una imagen nueva. Nulo si no llegó. */
    fun next(timeoutMs: Int): PreviewFrame?
}

/** Quien guarda el estado y recibe lo que pide el usuario. */
interface Control : AutoCloseable {
    interface Listener {
        fun onState(state: AppState)

        fun onLost()
    }

    fun send(message: ControlMessage)

    /** Cierra `control` y todo lo que abrió, aunque apenas esté arrancando. No regresa hasta que termine. */
    fun shutDown()
}

/** Resultado de instalar algo en Windows, en palabras para el usuario. */
data class SetupResult(
    val done: Boolean,
    val message: String,
)

/** Los programas a los que sale la imagen. */
interface OutputSetup {
    fun obsPluginInstalled(): Boolean

    fun installObsPlugin(): SetupResult

    fun virtualCameraInstalled(): Boolean

    /** Windows le pide permiso de administrador al usuario. */
    fun installVirtualCamera(): SetupResult
}
