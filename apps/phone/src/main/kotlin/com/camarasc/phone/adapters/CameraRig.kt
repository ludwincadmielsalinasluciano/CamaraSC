package com.camarasc.phone.adapters

import android.annotation.SuppressLint
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Surface
import com.camarasc.contracts.CameraSettings
import com.camarasc.contracts.PhoneIssue

/**
 * La cámara encendida. Se le dice qué se quiere y a dónde mandar la imagen, y ella llega ahí paso a paso:
 * abrir, conectar las salidas y repetir la toma. Todo ocurre en un solo hilo.
 */
class CameraRig(
    private val manager: CameraManager,
    private val catalog: CameraCatalog,
    /** Por qué no hay imagen; nulo cuando ya la hay. */
    private val onTrouble: (PhoneIssue?) -> Unit,
) {
    private data class Wiring(
        val cameraId: String,
        val surfaces: List<Surface>,
    )

    private val thread = HandlerThread("camara").apply { start() }
    private val handler = Handler(thread.looper)

    private var settings = CameraSettings()
    private var wanted: Wiring? = null
    private var wired: Wiring? = null
    private var device: CameraDevice? = null
    private var session: CameraCaptureSession? = null

    /** Quien atiende la cámara de ahora. Los avisos de una anterior ya no cuentan. */
    private var opened: DeviceEvents? = null

    /** Hay algo a medias: se sigue cuando la cámara avise. */
    private var busy = false
    private var failures = 0
    private var taken = false
    private var retired = mutableListOf<() -> Unit>()

    /** Con [surfaces] vacío, la cámara se apaga. [onReady] avisa cuando las salidas anteriores ya no se usan. */
    fun use(
        settings: CameraSettings,
        surfaces: List<Surface>,
        onReady: () -> Unit = {},
    ) {
        handler.post {
            this.settings = settings
            wanted = Wiring(settings.cameraId, surfaces).takeIf { surfaces.isNotEmpty() }
            retired += onReady
            advance()
        }
    }

    private fun advance() {
        if (busy) return
        val target = wanted
        when {
            target == null -> {
                shutDown()
                forgetTrouble()
            }
            device?.id != target.cameraId -> {
                shutDown()
                open(target.cameraId)
            }
            wired != target -> connect(target)
            else -> repeatCapture()
        }
        if (!busy && wired == wanted) retired.also { retired = mutableListOf() }.forEach { it() }
    }

    // Quien enciende la cámara ya comprobó el permiso.
    @SuppressLint("MissingPermission")
    private fun open(id: String) =
        attempt {
            busy = true
            val events = DeviceEvents().also { opened = it }
            manager.openCamera(id, events, handler)
        }

    private fun connect(target: Wiring) =
        attempt {
            busy = true
            session = null
            val events = SessionEvents(target)
            val camera = device ?: return@attempt
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val outputs = target.surfaces.map(::OutputConfiguration)
                camera.createCaptureSession(SessionConfiguration(SessionConfiguration.SESSION_REGULAR, outputs, handler::post, events))
            } else {
                @Suppress("DEPRECATION")
                camera.createCaptureSession(target.surfaces, events, handler)
            }
        }

    private fun repeatCapture() =
        attempt {
            val camera = device ?: return@attempt
            val request = camera.createCaptureRequest(CameraDevice.TEMPLATE_RECORD)
            wired?.surfaces?.forEach(request::addTarget)
            request.apply(settings, catalog.characteristics(camera.id))
            session?.setRepeatingRequest(request.build(), null, handler)
            forgetTrouble()
        }

    private fun shutDown() {
        opened = null
        device?.close()
        device = null
        session = null
        wired = null
    }

    /**
     * Otra app puede quitarnos la cámara en cualquier momento: se vuelve a intentar en un rato. Android avisa hasta dos
     * veces del mismo tropiezo, así que solo hay un reintento pendiente.
     */
    private fun recover(
        reason: String,
        takenByOther: Boolean = false,
    ) {
        Log.w(TAG, "Cámara interrumpida: $reason")
        failures++
        taken = taken || takenByOther
        // Un tropiezo suelto se arregla solo en el siguiente intento: no vale la pena asustar con él.
        if (taken) {
            onTrouble(PhoneIssue.CAMERA_TAKEN)
        } else if (failures > 1) {
            onTrouble(PhoneIssue.CAMERA_FAILED)
        }
        shutDown()
        busy = true
        handler.removeCallbacks(retry)
        handler.postDelayed(retry, RETRY_MS)
    }

    private fun forgetTrouble() {
        if (failures == 0) return
        failures = 0
        taken = false
        onTrouble(null)
    }

    private val retry =
        Runnable {
            busy = false
            advance()
        }

    private fun attempt(action: () -> Unit) {
        try {
            action()
        } catch (problem: CameraAccessException) {
            recover(problem.message.orEmpty(), problem.reason in busyReasons)
        } catch (problem: IllegalStateException) {
            recover(problem.message.orEmpty())
        } catch (problem: IllegalArgumentException) {
            recover(problem.message.orEmpty()) // Una de las superficies ya no existe.
        }
    }

    private inner class DeviceEvents : CameraDevice.StateCallback() {
        override fun onOpened(camera: CameraDevice) {
            if (opened !== this) return camera.close()
            device = camera
            busy = false
            advance()
        }

        override fun onDisconnected(camera: CameraDevice) = lose(camera, "la tomó otra app", takenByOther = true)

        override fun onError(
            camera: CameraDevice,
            error: Int,
        ) = lose(camera, "error $error", takenByOther = error == ERROR_CAMERA_IN_USE || error == ERROR_MAX_CAMERAS_IN_USE)

        private fun lose(
            camera: CameraDevice,
            reason: String,
            takenByOther: Boolean,
        ) {
            camera.close()
            if (opened === this) recover(reason, takenByOther)
        }
    }

    private inner class SessionEvents(
        private val target: Wiring,
    ) : CameraCaptureSession.StateCallback() {
        override fun onConfigured(configured: CameraCaptureSession) {
            if (configured.device != device) return
            session = configured
            wired = target
            busy = false
            advance()
        }

        override fun onConfigureFailed(failed: CameraCaptureSession) {
            if (failed.device == device) recover("no aceptó las salidas")
        }
    }

    private companion object {
        const val TAG = "CamaraSC"
        const val RETRY_MS = 1_000L
        val busyReasons = setOf(CameraAccessException.CAMERA_IN_USE, CameraAccessException.MAX_CAMERAS_IN_USE)
    }
}
