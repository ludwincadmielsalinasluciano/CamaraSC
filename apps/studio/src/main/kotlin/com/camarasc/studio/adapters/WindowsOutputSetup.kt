package com.camarasc.studio.adapters

import com.camarasc.studio.ports.OutputSetup
import com.camarasc.studio.ports.SetupResult
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.util.concurrent.TimeUnit
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.copyToRecursively

/** Instala el plugin en OBS y la cámara virtual en Windows. */
class WindowsOutputSetup(
    private val native: Path?,
    private val sharedData: Path = Path.of(System.getenv("ProgramData") ?: "C:\\ProgramData"),
    private val programs: Path = Path.of(System.getenv("ProgramFiles") ?: "C:\\Program Files"),
) : OutputSetup {
    private val pluginFolder get() = sharedData.resolve("obs-studio").resolve("plugins").resolve("camarasc")
    private val plugin get() = pluginFolder.resolve("bin").resolve("64bit").resolve(PLUGIN_DLL)
    private val camera get() = programs.resolve("CamaraSC").resolve("camara-virtual").resolve(CAMERA_DLL)

    override fun obsPluginInstalled() = Files.isRegularFile(plugin)

    @OptIn(ExperimentalPathApi::class)
    override fun installObsPlugin(): SetupResult {
        val source = native ?: return missingFiles
        return try {
            Files.createDirectories(plugin.parent)
            Files.copy(source.resolve(PLUGIN_DLL), plugin, REPLACE_EXISTING)
            val texts = source.resolve("obs-data")
            if (Files.isDirectory(texts)) {
                texts.copyToRecursively(pluginFolder.resolve("data"), followLinks = false, overwrite = true)
            }
            SetupResult(true, "Listo. Abre OBS otra vez y agrega la fuente «Teléfono (CamaraSC)».")
        } catch (_: IOException) {
            SetupResult(false, "No se pudo copiar. Cierra OBS y vuelve a intentarlo.")
        }
    }

    override fun virtualCameraInstalled() = Files.isRegularFile(camera)

    /**
     * La DLL la carga un servicio de Windows, así que debe estar en Archivos de programa: por eso el permiso.
     * Después, agregarla a la lista de cámaras se hace con la cuenta normal del usuario.
     */
    override fun installVirtualCamera(): SetupResult {
        val source = native?.resolve(CAMERA_DLL) ?: return missingFiles
        val script =
            "\$ErrorActionPreference='Stop'; New-Item -ItemType Directory -Force '${camera.parent}' | Out-Null; " +
                "Copy-Item -Force '$source' '$camera'; " +
                "\$r = Start-Process regsvr32 -ArgumentList '/s','\"$camera\"' -Wait -PassThru; exit \$r.ExitCode"
        val encoded =
            java.util.Base64
                .getEncoder()
                .encodeToString(script.toByteArray(Charsets.UTF_16LE))
        val elevated =
            "try { \$p = Start-Process powershell -Verb RunAs -WindowStyle Hidden -Wait -PassThru " +
                "-ArgumentList '-NoProfile','-EncodedCommand','$encoded'; exit \$p.ExitCode } catch { exit 1223 }"
        return when (run("powershell", "-NoProfile", "-Command", elevated)) {
            0 -> addToCameraList()
            CANCELLED -> SetupResult(false, "Windows no recibió el permiso. No se cambió nada.")
            else -> SetupResult(false, "No se pudo instalar. Cierra los programas que usen la cámara y vuelve a intentarlo.")
        }
    }

    private fun addToCameraList(): SetupResult {
        val added = run(native!!.resolve("camera-setup.exe").toString(), "agregar") == 0
        val message = if (added) "Lista. Elige «CamaraSC» como cámara en cualquier programa." else "Windows no aceptó la cámara virtual."
        return SetupResult(added, message)
    }

    private fun run(vararg command: String): Int {
        val process =
            ProcessBuilder(*command)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start()
        return if (process.waitFor(PATIENCE_MIN, TimeUnit.MINUTES)) process.exitValue() else CANCELLED
    }

    private companion object {
        const val PLUGIN_DLL = "camarasc.dll"
        const val CAMERA_DLL = "CamaraSC.VirtualCamera.dll"
        const val CANCELLED = 1223
        const val PATIENCE_MIN = 5L
        val missingFiles = SetupResult(false, "Faltan archivos del programa. Vuelve a instalar CamaraSC.")
    }
}
