package com.camarasc.control.app

import com.camarasc.control.adapters.FileChoicesStore
import com.camarasc.control.adapters.ProcessLauncher
import com.camarasc.control.ports.ServiceSpec
import com.camarasc.servicekit.DataFolder
import com.camarasc.servicekit.ServiceLog
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.StandardOpenOption.CREATE
import java.nio.file.StandardOpenOption.WRITE

/** Abre `control` y se queda hasta que pidan cerrar. Regresa enseguida si ya hay otro abierto. */
fun runControl(services: List<ServiceSpec>) {
    val folder = DataFolder.current()
    Files.createDirectories(folder.runLock.parent)
    FileChannel.open(folder.runLock, CREATE, WRITE).use { lockFile ->
        lockFile.tryLock() ?: return
        val log = ServiceLog.open(folder, "control")
        val service = ControlService(folder, FileChoicesStore(folder.choicesFile), services, ProcessLauncher(folder), log)
        service.start()
        service.awaitClose()
    }
}
