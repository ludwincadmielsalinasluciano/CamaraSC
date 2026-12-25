package com.camarasc.phone.adapters

import android.content.Context
import android.os.Build
import android.provider.Settings
import androidx.core.content.edit
import com.camarasc.phonelink.SavedComputer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.util.UUID

/** Lo que el teléfono recuerda entre una vez y otra: con qué PC se emparejó y quién es él. */
class ComputerStore(
    private val context: Context,
) {
    private val preferences = context.getSharedPreferences("camarasc", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    var computer: SavedComputer?
        get() =
            try {
                preferences.getString(COMPUTER, null)?.let { json.decodeFromString(SavedComputer.serializer(), it) }
            } catch (_: SerializationException) {
                null
            }
        set(value) = preferences.edit { putString(COMPUTER, value?.let { json.encodeToString(SavedComputer.serializer(), it) }) }

    /** Un número al azar: identifica esta instalación sin decir nada del teléfono ni de su dueño. */
    val deviceId: String
        get() =
            preferences.getString(DEVICE, null)
                ?: UUID.randomUUID().toString().also { preferences.edit { putString(DEVICE, it) } }

    val deviceName: String
        get() = Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME) ?: Build.MODEL

    private companion object {
        const val COMPUTER = "computer"
        const val DEVICE = "device"
    }
}
