package com.camarasc.studio

import com.camarasc.contracts.AppState
import com.camarasc.control.app.runControl
import com.camarasc.servicekit.DataFolder
import com.camarasc.studio.adapters.ControlKeeper
import com.camarasc.studio.ports.Control
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Salir tiene que cerrar todo, también si se pide cuando el programa apenas se está abriendo. */
class ControlKeeperTest {
    private val folder = DataFolder(Files.createTempDirectory("camarasc-salir"))
    private val silent =
        object : Control.Listener {
            override fun onState(state: AppState) = Unit

            override fun onLost() = Unit
        }

    @AfterTest
    fun clean() {
        folder.root.toFile().deleteRecursively()
    }

    @Test
    fun `salir mientras control se está abriendo lo espera y lo cierra`() {
        val keeper = ControlKeeper(folder, silent, slowControl(answers = true))
        val control = awaitLaunch()
        keeper.shutDown()
        assertFalse(control.isAlive)
        assertFalse(folder.runFile.exists(), "Se cerró por las buenas, no a la fuerza")
    }

    @Test
    fun `a un control que nunca contesta se le cierra a la fuerza`() {
        val keeper = ControlKeeper(folder, silent, slowControl(answers = false), answerLimitMs = 500)
        val control = awaitLaunch()
        keeper.shutDown()
        assertTrue(eventually { !control.isAlive })
    }

    private fun slowControl(answers: Boolean) =
        listOf(
            Path.of(System.getProperty("java.home"), "bin", "java").toString(),
            "-cp",
            System.getProperty("java.class.path"),
            SlowControl::class.java.name,
            folder.root.toString(),
            answers.toString(),
        )

    private fun awaitLaunch(): ProcessHandle {
        val marker = folder.root.resolve(SlowControl.MARKER)
        assertTrue(eventually { marker.exists() && marker.readText().isNotEmpty() })
        return ProcessHandle.of(marker.readText().toLong()).get()
    }

    private fun eventually(condition: () -> Boolean): Boolean {
        repeat(ATTEMPTS) {
            if (condition()) return true
            Thread.sleep(PAUSE_MS)
        }
        return condition()
    }

    private companion object {
        const val ATTEMPTS = 500
        const val PAUSE_MS = 20L
    }
}

/** Un `control` de verdad que tarda en abrir, como en una PC ocupada, o que se queda pasmado. */
object SlowControl {
    const val MARKER = "abriendo"
    private const val DELAY_MS = 1_000L

    @JvmStatic
    fun main(args: Array<String>) {
        Path.of(args[0], MARKER).writeText("${ProcessHandle.current().pid()}")
        Thread.sleep(if (args[1].toBoolean()) DELAY_MS else Long.MAX_VALUE)
        runControl(emptyList())
    }
}
