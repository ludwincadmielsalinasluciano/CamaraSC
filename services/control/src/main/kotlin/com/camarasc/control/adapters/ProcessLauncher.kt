package com.camarasc.control.adapters

import com.camarasc.control.ports.RunningService
import com.camarasc.control.ports.ServiceLauncher
import com.camarasc.control.ports.ServiceSpec
import com.camarasc.servicekit.DataFolder
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.CompletableFuture

/** Abre cada servicio como un programa aparte, con su salida en un archivo de la bitácora. */
class ProcessLauncher(
    private val folder: DataFolder,
) : ServiceLauncher {
    override fun launch(service: ServiceSpec): RunningService {
        Files.createDirectories(folder.logs)
        val output = folder.logs.resolve("${service.name}.out.log").toFile()
        val builder = ProcessBuilder(service.command).redirectErrorStream(true).redirectOutput(output)
        builder.environment()[DataFolder.ENVIRONMENT] = folder.root.toString()
        return try {
            RunningProcess(builder.start())
        } catch (problem: IOException) {
            NeverStarted(problem)
        }
    }

    private class RunningProcess(
        private val process: Process,
    ) : RunningService {
        override val finished: CompletableFuture<Int> = process.onExit().thenApply { it.exitValue() }

        override fun kill() {
            process.destroyForcibly()
        }
    }

    private class NeverStarted(
        problem: IOException,
    ) : RunningService {
        override val finished: CompletableFuture<Int> = CompletableFuture.failedFuture(problem)

        override fun kill() = Unit
    }
}
