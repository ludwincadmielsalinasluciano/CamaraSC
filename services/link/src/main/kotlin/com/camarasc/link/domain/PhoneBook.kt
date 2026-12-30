package com.camarasc.link.domain

import com.camarasc.contracts.PHONE_LINK_VERSION
import com.camarasc.contracts.PhoneMessage
import com.camarasc.contracts.Rejection
import kotlinx.serialization.Serializable
import java.security.MessageDigest

/** Un teléfono emparejado. De su clave solo se guarda la huella: con este archivo nadie puede entrar. */
@Serializable
data class KnownPhone(
    val id: String,
    val name: String,
    val keyHash: String,
)

sealed interface Admission {
    data class Accepted(
        val phone: KnownPhone,
        /** Clave nueva para el teléfono, si se acaba de emparejar. */
        val newKey: String? = null,
        /** La invitación con la que llegó, si traía una. */
        val code: String? = null,
    ) : Admission

    data class Refused(
        val reason: Rejection,
    ) : Admission
}

/** Los teléfonos emparejados y la decisión de quién entra. */
class PhoneBook(
    saved: List<KnownPhone>,
    private val desk: PairingDesk,
    private val newKey: () -> String,
    private val save: (List<KnownPhone>) -> Unit,
) {
    private val phones = saved.associateBy { it.id }.toMutableMap()

    @Synchronized
    fun all(): List<KnownPhone> = phones.values.toList()

    @Synchronized
    fun admit(hello: PhoneMessage.Hello): Admission {
        if (hello.protocol != PHONE_LINK_VERSION) return Admission.Refused(Rejection.VERSION)
        val known = phones[hello.deviceId]
        val key = hello.key
        if (known != null && key != null && sameHash(known.keyHash, hash(key))) return Admission.Accepted(known, code = hello.code)
        val code = hello.code ?: return Admission.Refused(Rejection.NOT_PAIRED)
        return if (desk.redeem(code)) pair(hello) else Admission.Refused(Rejection.CODE_EXPIRED)
    }

    @Synchronized
    fun forget(id: String): Boolean = (phones.remove(id) != null).also { if (it) save(all()) }

    private fun pair(hello: PhoneMessage.Hello): Admission {
        val key = newKey()
        val phone = KnownPhone(hello.deviceId, hello.deviceName.take(MAX_NAME).ifBlank { "Teléfono" }, hash(key))
        phones[phone.id] = phone
        save(all())
        return Admission.Accepted(phone, key, hello.code)
    }

    private fun hash(key: String): String =
        MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }

    /** Tarda lo mismo acierte o no, para no dar pistas. */
    private fun sameHash(
        one: String,
        other: String,
    ) = MessageDigest.isEqual(one.toByteArray(), other.toByteArray())

    private companion object {
        const val MAX_NAME = 40
    }
}
