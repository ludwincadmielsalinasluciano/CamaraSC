package com.camarasc.control.adapters

import com.camarasc.control.domain.UserChoices
import com.camarasc.control.ports.ChoicesStore
import com.camarasc.servicekit.writeSafely
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

class FileChoicesStore(
    private val file: Path,
) : ChoicesStore {
    private val json =
        Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
            prettyPrint = true
        }

    /** Un archivo que falta o no se entiende vuelve a los valores de fábrica. */
    override fun load(): UserChoices =
        try {
            json.decodeFromString(UserChoices.serializer(), Files.readString(file))
        } catch (_: IOException) {
            UserChoices()
        } catch (_: SerializationException) {
            UserChoices()
        }

    override fun save(choices: UserChoices) = file.writeSafely(json.encodeToString(UserChoices.serializer(), choices).toByteArray())
}
