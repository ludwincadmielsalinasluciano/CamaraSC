package com.camarasc.studio.adapters

import java.io.File
import java.nio.file.Files
import java.nio.file.Path

/** Dónde están las piezas de este programa y cómo abrirlo otra vez como un servicio. */
object ProgramFiles {
    /** La carpeta con el motor y las DLL. En el programa instalado la dice Compose; al desarrollar, la variable. */
    val native: Path? =
        listOfNotNull(
            System.getProperty("camarasc.native"),
            System.getenv("CAMARASC_NATIVE"),
            System.getProperty("compose.application.resources.dir"),
        ).map(Path::of).find { Files.isRegularFile(it.resolve("engine.exe")) }

    fun serviceCommand(service: String): List<String> {
        val program =
            ProcessHandle
                .current()
                .info()
                .command()
                .orElseThrow()
        val argument = "--servicio=$service"
        if (!File(program).name.startsWith("java", ignoreCase = true)) return listOf(program, argument)
        val classPath = System.getProperty("java.class.path")
        val carried = listOf("camarasc.data", "camarasc.native").mapNotNull { key -> System.getProperty(key)?.let { "-D$key=$it" } }
        return listOf(program, "--enable-native-access=ALL-UNNAMED") + carried +
            listOf("-cp", classPath, "com.camarasc.studio.app.MainKt", argument)
    }
}
