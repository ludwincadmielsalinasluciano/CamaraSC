package com.camarasc.link.adapters

import com.camarasc.link.domain.KnownPhone
import com.camarasc.link.ports.PhoneStore
import com.camarasc.servicekit.writeSafely
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

class FilePhoneStore(
    private val file: Path,
) : PhoneStore {
    private val serializer = ListSerializer(KnownPhone.serializer())

    override fun load(): List<KnownPhone> =
        try {
            Json.decodeFromString(serializer, Files.readString(file))
        } catch (_: IOException) {
            emptyList()
        } catch (_: SerializationException) {
            emptyList()
        }

    override fun save(phones: List<KnownPhone>) = file.writeSafely(Json.encodeToString(serializer, phones).toByteArray())
}
