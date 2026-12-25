package com.camarasc.studio.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.camarasc.control.app.runControl
import com.camarasc.control.ports.ServiceSpec
import com.camarasc.link.app.runLink
import com.camarasc.servicekit.DataFolder
import com.camarasc.studio.adapters.ControlKeeper
import com.camarasc.studio.adapters.ProgramFiles
import com.camarasc.studio.adapters.SharedPreview
import com.camarasc.studio.adapters.WindowsOutputSetup
import com.camarasc.studio.ui.BrandPainter
import com.camarasc.studio.ui.StudioScreen
import com.camarasc.studio.ui.darkenTitleBar
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.awt.Dimension
import java.awt.GraphicsEnvironment
import kotlin.system.exitProcess

private const val SERVICE_ARGUMENT = "--servicio="

/** El mismo programa es la ventana y, según cómo se abra, cada servicio en su propio proceso. */
fun main(args: Array<String>) {
    when (args.firstOrNull { it.startsWith(SERVICE_ARGUMENT) }?.removePrefix(SERVICE_ARGUMENT)) {
        "control" -> runService { runControl(services()) }
        "link" -> runService { runLink(ProgramFiles.native) }
        else -> runStudio()
    }
}

/**
 * Si un servicio truena, tiene que terminar para que lo vuelvan a abrir. Sin esto, el programa ya instalado enseña un
 * aviso de Windows y se queda abierto detrás de él.
 */
private fun runService(run: () -> Unit) {
    Thread.currentThread().setUncaughtExceptionHandler { _, problem ->
        problem.printStackTrace()
        exitProcess(1)
    }
    run()
}

private fun services(): List<ServiceSpec> {
    val engine = ProgramFiles.native?.resolve("engine.exe")
    return listOfNotNull(
        engine?.let { ServiceSpec("engine", listOf(it.toString())) },
        ServiceSpec("link", ProgramFiles.serviceCommand("link")),
    )
}

private fun runStudio() {
    val folder = DataFolder.current()
    val single = SingleWindow(folder)
    if (!single.claim()) return
    application {
        val scope = rememberCoroutineScope()
        val model = remember { StudioModel(scope, WindowsOutputSetup(ProgramFiles.native)) { ControlKeeper(folder, it) } }
        var visible by remember { mutableStateOf(true) }

        fun quit() {
            visible = false
            scope.launch {
                model.shutDown()
                exitApplication()
            }
        }
        LaunchedEffect(Unit) {
            while (true) {
                if (single.wasCalled()) visible = true
                delay(CALL_CHECK_MS)
            }
        }
        // Cerrar la ventana no corta la transmisión: el programa sigue junto al reloj.
        Tray(BrandPainter, tooltip = "CamaraSC", onAction = { visible = true }) {
            Item("Abrir CamaraSC") { visible = true }
            Item("Salir") { quit() }
        }
        StudioWindow(model, visible, onHide = { visible = false }, onQuit = ::quit)
    }
}

@Composable
private fun StudioWindow(
    model: StudioModel,
    visible: Boolean,
    onHide: () -> Unit,
    onQuit: () -> Unit,
) = Window(
    onCloseRequest = onHide,
    visible = visible,
    title = "CamaraSC",
    icon = BrandPainter,
    state = rememberWindowState(size = remember { startSize() }),
) {
    LaunchedEffect(window) {
        window.minimumSize = Dimension(MIN_WIDTH, MIN_HEIGHT)
        darkenTitleBar(window.windowHandle)
    }
    StudioScreen(model, visible, openPreview = ::SharedPreview, onQuit = onQuit)
}

/** Abre amplia, pero siempre dentro de la pantalla y sin tapar la barra de tareas. */
private fun startSize(): DpSize {
    val screen = GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
    return DpSize(minOf(START_WIDTH, screen.width - MARGIN).dp, minOf(START_HEIGHT, screen.height - MARGIN).dp)
}

private const val CALL_CHECK_MS = 300L
private const val MIN_WIDTH = 800
private const val MIN_HEIGHT = 540
private const val START_WIDTH = 1360
private const val START_HEIGHT = 860
private const val MARGIN = 40
