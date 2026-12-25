package com.camarasc.servicekit

import java.nio.file.Files
import java.util.logging.FileHandler
import java.util.logging.Logger
import java.util.logging.SimpleFormatter

/** Bitácora de cada servicio en su propio archivo. Nunca se escriben ahí claves ni códigos. */
object ServiceLog {
    private const val MAX_BYTES = 1_000_000
    private const val FILES = 2

    fun open(
        folder: DataFolder,
        service: String,
    ): Logger {
        Files.createDirectories(folder.logs)
        System.setProperty("java.util.logging.SimpleFormatter.format", "%1\$tF %1\$tT %4\$s %5\$s%6\$s%n")
        val file = FileHandler("${folder.logs}/$service.%g.log", MAX_BYTES, FILES, true)
        file.encoding = "UTF-8"
        file.formatter = SimpleFormatter()
        return Logger.getLogger("camarasc.$service").apply { addHandler(file) }
    }
}
