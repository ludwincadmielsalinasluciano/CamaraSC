package com.camarasc.studio.app

import com.camarasc.contracts.AppState
import com.camarasc.contracts.CameraSettings
import com.camarasc.contracts.ControlMessage
import com.camarasc.contracts.OutputSettings
import com.camarasc.contracts.ViewSettings
import com.camarasc.studio.ports.Control
import com.camarasc.studio.ports.OutputSetup
import com.camarasc.studio.ports.SetupResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Lo que la ventana sabe además del estado que reparte `control`. */
data class SetupState(
    val obsPlugin: Boolean = false,
    val virtualCamera: Boolean = false,
    val working: Boolean = false,
    val result: SetupResult? = null,
)

/** Une la ventana con `control`: el estado baja y lo que pide el usuario sube. */
class StudioModel(
    private val scope: CoroutineScope,
    private val setup: OutputSetup,
    openControl: (Control.Listener) -> Control,
) : Control.Listener {
    private val received = MutableStateFlow<AppState?>(null)
    private val setupStatus = MutableStateFlow(SetupState(setup.obsPluginInstalled(), setup.virtualCameraInstalled()))

    /** Nulo mientras no haya conexión con `control`. */
    val state: StateFlow<AppState?> = received
    val setupState: StateFlow<SetupState> = setupStatus
    private val control = openControl(this)

    override fun onState(state: AppState) {
        received.value = state
    }

    override fun onLost() {
        received.value = null
    }

    fun change(view: ViewSettings) = control.send(ControlMessage.SetView(view))

    fun change(output: OutputSettings) = control.send(ControlMessage.SetOutput(output))

    fun change(
        phoneId: String,
        camera: CameraSettings,
    ) = control.send(ControlMessage.SetCamera(phoneId, camera))

    fun select(phoneId: String) = control.send(ControlMessage.SelectSource(phoneId))

    fun forget(phoneId: String) = control.send(ControlMessage.ForgetPhone(phoneId))

    fun installObsPlugin() = install(setup::installObsPlugin)

    fun installVirtualCamera() = install(setup::installVirtualCamera)

    /** Cierra todos los servicios y espera a que terminen. */
    suspend fun shutDown() = withContext(Dispatchers.IO) { control.shutDown() }

    private fun install(action: () -> SetupResult) {
        if (setupStatus.value.working) return
        setupStatus.update { it.copy(working = true, result = null) }
        scope.launch(Dispatchers.IO) {
            val result = action()
            setupStatus.value = SetupState(setup.obsPluginInstalled(), setup.virtualCameraInstalled(), result = result)
        }
    }
}
