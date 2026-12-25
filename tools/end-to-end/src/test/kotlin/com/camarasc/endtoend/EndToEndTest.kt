package com.camarasc.endtoend

import com.camarasc.contracts.ControlMessage
import com.camarasc.contracts.VideoCodec
import com.camarasc.contracts.ViewSettings
import com.camarasc.endtoend.Corner.BLUE
import com.camarasc.endtoend.Corner.LIME
import com.camarasc.endtoend.Corner.RED
import com.camarasc.endtoend.Corner.WHITE
import com.camarasc.fakephone.FakePhone
import com.camarasc.framebus.SharedFrames
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.MethodOrderer
import org.junit.jupiter.api.Order
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.TestMethodOrder
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Todo CamaraSC con un teléfono simulado: del video comprimido a la imagen que lee OBS. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation::class)
class EndToEndTest {
    private val adbBefore = adbIsOpen()
    private val app = RunningApp()
    private val program = SharedFrames(SharedFrames.PROGRAM)
    private val audio = SharedFrames(SharedFrames.AUDIO)
    private val phone by lazy { FakePhone(app.invitation()) }

    @AfterAll
    fun closeEverything() {
        phone.close()
        program.close()
        audio.close()
        app.close()
    }

    @Test
    @Order(1)
    fun `antes de que llegue un teléfono ya hay imagen de espera`() {
        app.awaitState("que abran los servicios") { state -> state.services.size == 2 && state.services.all { it.running } }
        val frame = awaitValue("la imagen de espera") { program.next(100) }
        assertEquals(1920 to 1080, frame.width to frame.height)
        assertTrue(frame.corners().none { it in listOf(RED, LIME, BLUE) })
    }

    @Test
    @Order(2)
    fun `un teléfono nuevo se empareja y sale al aire solo, con sus colores`() {
        assertNull(phone.computer.key)
        app.awaitState("el teléfono") { it.activeOne?.connected == true }
        awaitCorners(RED, LIME, BLUE, WHITE)
        assertNotEquals(null, phone.computer.key)
    }

    @Test
    @Order(3)
    fun `la imagen va fluida y con poco retraso`() {
        val engine = app.awaitState("30 cuadros por segundo") { abs((it.engine?.fps ?: 0.0) - 30) < 2 }.engine!!
        println("1080p30: ${engine.fps} fps, retraso ${engine.latencyMs} ms, trabajo ${engine.workMs} ms, ${engine.decoder}")
        assertTrue(engine.latencyMs < 100, "retraso de ${engine.latencyMs} ms")
    }

    @Test
    @Order(4)
    fun `el sonido del teléfono llega con el video`() {
        val chunk = awaitValue("el sonido") { audio.next(100) }
        assertEquals(1, chunk.height)
        val loudest =
            chunk.data
                .toList()
                .chunked(2)
                .maxOf { (low, high) -> abs((high.toInt() shl 8) or (low.toInt() and 0xFF)) }
        assertTrue(loudest in 7_000..8_100, "volumen de $loudest")
    }

    @Test
    @Order(5)
    fun `el espejo cambia lo que ve OBS y no toca la cámara`() {
        val before = phone.camera
        app.send(ControlMessage.SetView(ViewSettings(mirror = true)))
        awaitCorners(LIME, RED, WHITE, BLUE)
        assertEquals(before, phone.camera)
        app.send(ControlMessage.SetView(ViewSettings()))
        awaitCorners(RED, LIME, BLUE, WHITE)
    }

    @Test
    @Order(6)
    fun `cambiar la cámara a 60 cuadros y HEVC llega al teléfono y vuelve en la imagen`() {
        val id = app.state.activePhone!!
        val wanted =
            app.state.cameras
                .getValue(id)
                .copy(fps = 60, codec = VideoCodec.HEVC)
        app.send(ControlMessage.SetCamera(id, wanted))
        val engine = app.awaitState("60 cuadros por segundo") { abs((it.engine?.fps ?: 0.0) - 60) < 3 }.engine!!
        println("1080p60 HEVC: ${engine.fps} fps, retraso ${engine.latencyMs} ms, trabajo ${engine.workMs} ms")
        assertEquals(VideoCodec.HEVC, phone.camera?.codec)
        awaitCorners(RED, LIME, BLUE, WHITE)
    }

    @Test
    @Order(7)
    fun `si el motor se cae, vuelve solo y la imagen regresa`() {
        val before = app.process("engine")
        before.destroyForcibly()
        app.awaitState("el motor otra vez") { state -> state.services.any { it.name == "engine" && it.running && it.restarts > 0 } }
        assertNotEquals(before.pid(), app.process("engine").pid())
        awaitFreshImage()
    }

    @Test
    @Order(8)
    fun `si se cae la conexión con los teléfonos, el teléfono vuelve sin emparejarse otra vez`() {
        val key = phone.computer.key
        app.process("link").destroyForcibly()
        app.awaitState("el servicio otra vez") { state -> state.services.any { it.name == "link" && it.running && it.restarts > 0 } }
        app.awaitState("el teléfono otra vez") { it.activeOne?.connected == true && (it.engine?.fps ?: 0.0) > 50 }
        assertEquals(key, phone.computer.key)
        awaitFreshImage()
    }

    @Test
    @Order(9)
    fun `si se cae control, el nuevo abre sus servicios y los viejos se van`() {
        val old = listOf("engine", "link").map(app::process)
        app.replaceControl()
        app.awaitState("el teléfono otra vez") { it.activeOne?.connected == true && (it.engine?.fps ?: 0.0) > 50 }
        assertTrue(old.none { it.isAlive })
        assertTrue(listOf("engine", "link").map(app::process).all { it.isAlive })
        awaitFreshImage()
    }

    @Test
    @Order(10)
    fun `salir cierra todos los procesos`() {
        val children = listOf("engine", "link").map(app::process)
        app.send(ControlMessage.Shutdown)
        app.control.onExit().join()
        assertTrue(children.none { it.isAlive })
        // También después de que `link` se cayó: el adb que abrió no se queda olvidado.
        assertTrue(adbBefore || !adbIsOpen())
    }

    private fun adbIsOpen() =
        ProcessHandle.allProcesses().anyMatch {
            it
                .info()
                .command()
                .orElse("")
                .endsWith("adb.exe")
        }

    private fun awaitCorners(vararg wanted: Corner) {
        awaitValue("la imagen con ${wanted.toList()}") { program.next(100)?.takeIf { it.corners() == wanted.toList() } }
    }

    /** Dos cuadros distintos con el video del teléfono, no uno viejo que quedó en memoria. */
    private fun awaitFreshImage() {
        repeat(2) { awaitCorners(RED, LIME, BLUE, WHITE) }
    }
}
