package com.camarasc.servicekit

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.IOException
import java.nio.file.Files

/** En qué puerto está `control` y la clave para entrar. Cambian en cada arranque. */
@Serializable
data class RunInfo(
    val port: Int,
    val token: String,
) {
    fun save(folder: DataFolder) = folder.runFile.writeSafely(Json.encodeToString(serializer(), this).toByteArray())

    companion object {
        /** Nulo si `control` no está abierto. */
        fun load(folder: DataFolder): RunInfo? =
            try {
                Json.decodeFromString(serializer(), Files.readString(folder.runFile))
            } catch (_: IOException) {
                null
            } catch (_: SerializationException) {
                null
            }
    }
}
