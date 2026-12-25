package com.camarasc.servicekit

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

/** La carpeta donde CamaraSC guarda lo suyo. */
class DataFolder(
    val root: Path,
) {
    /** Dónde encontrar a `control` mientras está abierto. */
    val runFile: Path get() = root.resolve("run").resolve("control.json")
    val runLock: Path get() = root.resolve("run").resolve("control.lock")
    val choicesFile: Path get() = root.resolve("choices.json")
    val phonesFile: Path get() = root.resolve("link").resolve("phones.json")
    val identityFile: Path get() = root.resolve("link").resolve("identity.p12")

    /** Qué adb abrió CamaraSC, mientras siga abierto. */
    val adbOwnership: Path get() = root.resolve("run").resolve("adb.txt")
    val logs: Path get() = root.resolve("logs")

    companion object {
        const val ENVIRONMENT = "CAMARASC_DATA"

        fun current(): DataFolder {
            val chosen = System.getProperty("camarasc.data") ?: System.getenv(ENVIRONMENT)
            return DataFolder(if (chosen.isNullOrBlank()) Path.of(System.getenv("LOCALAPPDATA"), "CamaraSC") else Path.of(chosen))
        }
    }
}

/** Escribe completo o nada: si se va la luz a la mitad queda la versión anterior. */
fun Path.writeSafely(content: ByteArray) {
    Files.createDirectories(parent)
    val draft = resolveSibling("$fileName.nuevo")
    Files.write(draft, content)
    Files.move(draft, this, ATOMIC_MOVE, REPLACE_EXISTING)
}
