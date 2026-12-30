package com.camarasc.studio.app

import com.camarasc.servicekit.DataFolder
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption.CREATE
import java.nio.file.StandardOpenOption.WRITE

/** Una sola ventana a la vez. Abrir el programa otra vez trae al frente la que ya está, aunque esté minimizada. */
class SingleWindow(
    folder: DataFolder,
) {
    private val run: Path = folder.runFile.parent
    private val callFile = run.resolve("studio.llamada")
    private var lock: FileLock? = null

    /** Falso si ya había una. */
    fun claim(): Boolean {
        Files.createDirectories(run)
        lock = FileChannel.open(run.resolve("studio.lock"), CREATE, WRITE).tryLock()
        return lock != null
    }

    /** Le pide a la que ya está que se muestre. */
    fun call() {
        Files.writeString(callFile, "")
    }

    /** Verdadero si alguien quiso abrir el programa otra vez desde la última pregunta. */
    fun wasCalled(): Boolean = Files.deleteIfExists(callFile)
}
