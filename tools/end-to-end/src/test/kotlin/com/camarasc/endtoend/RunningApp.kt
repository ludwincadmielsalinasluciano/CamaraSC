package com.camarasc.endtoend

import com.camarasc.contracts.AppState
import com.camarasc.contracts.ControlMessage
import com.camarasc.contracts.PairingUri
import com.camarasc.contracts.Role
import com.camarasc.servicekit.ControlClient
import com.camarasc.servicekit.DataFolder
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import kotlin.io.path.Path
import kotlin.test.fail

/** CamaraSC completo, sin ventana: cada servicio en su propio proceso y con una carpeta de datos aparte. */
class RunningApp : AutoCloseable {
    private val folder = DataFolder(Files.createTempDirectory("camarasc-completo"))
    private val native = System.getProperty("camarasc.native")
    var control: Process = startControl()
        private set

    @Volatile var state = AppState()
        private set
    private val client =
        ControlClient(
            folder,
            Role.STUDIO,
            object : ControlClient.Listener {
                override fun onState(state: AppState) {
                    this@RunningApp.state = state
                }
            },
        )

    fun send(message: ControlMessage) = client.send(message)

    fun awaitState(
        what: String,
        condition: (AppState) -> Boolean,
    ): AppState = awaitValue(what) { state.takeIf(condition) }

    fun invitation(): PairingUri {
        val uri =
            awaitState("una invitación") { !it.pairing?.invitations.isNullOrEmpty() }
                .pairing!!
                .invitations
                .first()
                .uri
        return PairingUri.parse(uri)!!
    }

    /** Mata a `control` y abre otro, como hace la ventana cuando se cae. */
    fun replaceControl() {
        control.destroyForcibly().waitFor()
        state = AppState()
        control = startControl()
    }

    /** El proceso de un servicio, buscado entre los que abrió `control`. */
    fun process(service: String): ProcessHandle {
        val program = if (service == "engine") "engine.exe" else "java.exe"
        return control
            .toHandle()
            .children()
            .filter { child ->
                child
                    .info()
                    .command()
                    .map { Path(it).fileName.toString() == program }
                    .orElse(false)
            }.findFirst()
            .orElseThrow()
    }

    override fun close() {
        client.send(ControlMessage.Shutdown)
        if (!control.waitFor(CLOSE_TIMEOUT_S, TimeUnit.SECONDS)) {
            control.descendants().forEach(ProcessHandle::destroyForcibly)
            control.destroyForcibly()
        }
        client.close()
        folder.root.toFile().deleteRecursively()
    }

    private fun startControl(): Process {
        val java = Path(System.getProperty("java.home"), "bin", "java.exe").toString()
        val command =
            listOf(java, "--enable-native-access=ALL-UNNAMED", "-Dcamarasc.native=$native") +
                listOf("-cp", System.getProperty("camarasc.classpath"), "com.camarasc.studio.app.MainKt", "--servicio=control")
        val builder = ProcessBuilder(command).inheritIO()
        builder.environment()[DataFolder.ENVIRONMENT] = folder.root.toString()
        builder.environment()["CAMARASC_LISTEN"] = "127.0.0.1" // Para que Windows no pregunte por el firewall.
        builder.environment()["CAMARASC_USB"] = "no" // Para no invitar al teléfono de verdad que esté conectado.
        return builder.start()
    }

    private companion object {
        const val CLOSE_TIMEOUT_S = 10L
    }
}

private const val PATIENCE_MS = 20_000L
private const val LOOK_EVERY_MS = 20L

fun <T : Any> awaitValue(
    what: String,
    look: () -> T?,
): T {
    val limit = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(PATIENCE_MS)
    while (System.nanoTime() < limit) {
        look()?.let { return it }
        Thread.sleep(LOOK_EVERY_MS)
    }
    fail("No llegó $what")
}
