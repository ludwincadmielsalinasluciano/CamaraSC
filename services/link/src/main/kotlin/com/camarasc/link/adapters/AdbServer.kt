package com.camarasc.link.adapters

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import java.util.logging.Logger

/**
 * El programa adb. Al salir solo se cierra si lo abrió CamaraSC, porque puede estar en uso por otro programa.
 * De quién es queda anotado en [ownership]: si `link` se cae, el siguiente todavía sabe que debe cerrarlo.
 */
class AdbServer(
    private val program: Path?,
    private val ownership: Path,
    private val log: Logger,
) {
    fun start() {
        if (!run("start-server")) return
        val server =
            ProcessHandle
                .allProcesses()
                .filter(::isServer)
                .findFirst()
                .orElse(null) ?: return
        Files.createDirectories(ownership.parent)
        Files.writeString(ownership, server.signature())
    }

    fun stopIfOurs() {
        if (!Files.isRegularFile(ownership)) return
        val signature = Files.readString(ownership)
        val pid = signature.substringBefore(' ').toLongOrNull()
        val ours = pid != null && ProcessHandle.of(pid).map { it.signature() == signature }.orElse(false)
        if (ours) run("kill-server")
        Files.delete(ownership)
    }

    /** Windows reutiliza los números de proceso: la hora de inicio los distingue. */
    private fun ProcessHandle.signature() = "${pid()} ${info().startInstant().map { it.toEpochMilli() }.orElse(0)}"

    /** Se comparan los archivos y no sus nombres: Windows puede dar otra ruta al mismo programa. */
    private fun isServer(process: ProcessHandle): Boolean {
        val file =
            process
                .info()
                .command()
                .map { Path.of(it) }
                .orElse(null)
        return program != null && file?.fileName == program.fileName && Files.isSameFile(file, program)
    }

    private fun run(command: String): Boolean {
        val executable = program ?: return false
        return try {
            val process =
                ProcessBuilder(executable.toString(), command)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start()
            process.waitFor(TIMEOUT_S, TimeUnit.SECONDS) && process.exitValue() == 0
        } catch (problem: IOException) {
            log.warning("No se pudo usar adb: ${problem.message}")
            false
        }
    }

    companion object {
        private const val TIMEOUT_S = 10L

        /** El que viene con CamaraSC y, si no, el de Android Studio. */
        fun findProgram(nativeFolder: Path?): Path? =
            listOfNotNull(
                nativeFolder?.resolve("adb")?.resolve("adb.exe"),
                System.getenv("LOCALAPPDATA")?.let { Path.of(it, "Android", "Sdk", "platform-tools", "adb.exe") },
            ).find(Files::isRegularFile)
    }
}
