package com.camarasc.control

import com.camarasc.contracts.AppState
import com.camarasc.contracts.ControlMessage
import com.camarasc.contracts.EngineStatus
import com.camarasc.contracts.Phone
import com.camarasc.contracts.Role
import com.camarasc.contracts.ViewSettings
import com.camarasc.control.adapters.FileChoicesStore
import com.camarasc.control.app.ControlService
import com.camarasc.control.ports.RunningService
import com.camarasc.control.ports.ServiceLauncher
import com.camarasc.control.ports.ServiceSpec
import com.camarasc.servicekit.ControlClient
import com.camarasc.servicekit.DataFolder
import com.camarasc.servicekit.RunInfo
import java.net.URI
import java.net.http.HttpClient
import java.net.http.WebSocket
import java.nio.file.Files
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.logging.Logger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** `control` de verdad, con conexiones de verdad y servicios de mentira. */
class ControlServiceTest {
    private class FakeService : RunningService {
        override val finished = CompletableFuture<Int>()
        var killed = false

        override fun kill() {
            killed = true
            finished.complete(1)
        }
    }

    private class Client(
        folder: DataFolder,
        role: Role,
    ) : ControlClient.Listener {
        @Volatile var state: AppState? = null
        val connection = ControlClient(folder, role, this)

        override fun onState(state: AppState) {
            this.state = state
        }
    }

    private val folder = DataFolder(Files.createTempDirectory("camarasc-control"))
    private val launched = CopyOnWriteArrayList<FakeService>()
    private val service = newService()

    private fun newService(specs: List<ServiceSpec> = listOf(ServiceSpec("engine", listOf("engine")))): ControlService {
        val launcher = ServiceLauncher { FakeService().also(launched::add) }
        return ControlService(folder, FileChoicesStore(folder.choicesFile), specs, launcher, Logger.getAnonymousLogger())
    }

    private fun eventually(condition: () -> Boolean) {
        val deadline = System.nanoTime() + 5_000_000_000
        while (!condition() && System.nanoTime() < deadline) Thread.sleep(5)
        assertTrue(condition(), "No pasó a tiempo")
    }

    /** Con límite: si el aviso de cerrar se pierde, la prueba falla en vez de esperar para siempre. */
    private fun ControlService.awaitCloseInTime() = CompletableFuture.runAsync(::awaitClose).get(20, TimeUnit.SECONDS)

    @AfterTest
    fun `limpiar la carpeta de la prueba`() {
        folder.root.toFile().deleteRecursively()
    }

    @Test
    fun `lo que pide uno le llega a todos y sobrevive a un reinicio`() {
        service.start()
        val studio = Client(folder, Role.STUDIO)
        val engine = Client(folder, Role.ENGINE)
        eventually { studio.state != null && engine.state != null }
        studio.connection.send(ControlMessage.SetView(ViewSettings(mirror = true)))
        eventually { engine.state?.view?.mirror == true }
        engine.connection.send(ControlMessage.EngineReport(EngineStatus(fps = 30.0)))
        eventually { studio.state?.engine?.fps == 30.0 }

        studio.connection.send(ControlMessage.Shutdown)
        eventually { engine.state?.closing == true }
        launched.single().finished.complete(0)
        service.awaitCloseInTime()
        assertEquals(null, RunInfo.load(folder))
        assertTrue(FileChoicesStore(folder.choicesFile).load().view.mirror)
        listOf(studio, engine).forEach { it.connection.close() }
    }

    @Test
    fun `reabre el servicio que se cae y cierra al que no se quiere ir`() {
        service.start()
        val studio = Client(folder, Role.STUDIO)
        eventually { launched.size == 1 }
        launched[0].finished.complete(139)
        eventually {
            launched.size == 2 &&
                studio.state
                    ?.services
                    ?.single()
                    ?.let { it.running && it.restarts == 1 } == true
        }
        studio.connection.send(ControlMessage.Shutdown)
        service.awaitCloseInTime()
        assertTrue(launched[1].killed)
        assertEquals(2, launched.size)
        studio.connection.close()
    }

    @Test
    fun `un servicio no se queda con un control que no lo abrió, y la ventana sí`() {
        service.start()
        val studio = Client(folder, Role.STUDIO)
        val engine = Client(folder, Role.ENGINE)
        eventually { studio.state != null && engine.state != null }
        assertFalse(engine.connection.isOrphan)
        studio.connection.send(ControlMessage.Shutdown)
        service.awaitCloseInTime()

        eventually { studio.state?.closing == true }

        val next = newService()
        next.start()
        eventually { engine.connection.isOrphan && studio.state?.closing == false }
        assertFalse(engine.connection.isConnected)
        assertFalse(studio.connection.isOrphan)
        studio.connection.send(ControlMessage.Shutdown)
        next.awaitCloseInTime()
        listOf(studio, engine).forEach { it.connection.close() }
    }

    @Test
    fun `lo que se manda apenas hay conexión no se pierde`() {
        // Es cuestión de microsegundos: una sola conexión casi siempre sale bien, aunque el orden esté mal.
        repeat(40) {
            val quick = newService(specs = emptyList()).apply { start() }
            val studio = Client(folder, Role.STUDIO)
            while (!studio.connection.send(ControlMessage.Shutdown)) Thread.onSpinWait()
            quick.awaitCloseInTime()
            studio.connection.close()
        }
    }

    @Test
    fun `sin la clave o desde una página web no se entra`() {
        service.start()
        val info = assertNotNull(RunInfo.load(folder))
        val rightAddress = "ws://127.0.0.1:${info.port}/?token=${info.token}"
        assertFailsWith<CompletionException> { open("ws://127.0.0.1:${info.port}/?token=otra") }
        assertFailsWith<CompletionException> { open(rightAddress, origin = "https://ejemplo.com") }
        open(rightAddress).abort()
    }

    @Test
    fun `un informe de quien no lo mide no cambia nada`() {
        service.start()
        val studio = Client(folder, Role.STUDIO)
        val link = Client(folder, Role.LINK)
        eventually { studio.connection.isConnected && link.connection.isConnected && studio.state != null }
        studio.connection.send(ControlMessage.LinkReport(listOf(Phone("falso", "Falso", 1))))
        link.connection.send(ControlMessage.LinkReport(listOf(Phone("bueno", "Bueno", 2, connected = true))))
        eventually { studio.state?.phones?.isNotEmpty() == true }
        assertEquals(listOf("bueno"), studio.state?.phones?.map { it.id })
        assertFalse(launched.isEmpty())
        listOf(studio, link).forEach { it.connection.close() }
    }

    private fun open(
        address: String,
        origin: String? = null,
    ): WebSocket {
        val builder = HttpClient.newHttpClient().newWebSocketBuilder()
        origin?.let { builder.header("Origin", it) }
        return builder.buildAsync(URI(address), object : WebSocket.Listener {}).join()
    }
}
