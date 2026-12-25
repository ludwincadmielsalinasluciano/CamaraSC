package com.camarasc.link.domain

/** Reparte códigos de un solo uso para que un teléfono nuevo pueda entrar. */
class PairingDesk(
    private val now: () -> Long,
    private val newCode: () -> String,
) {
    data class Ticket(
        val code: String,
        val expiresAtMs: Long,
    )

    private val valid = mutableMapOf<String, Ticket>()
    private var shown: Ticket? = null

    /** El código que se muestra en pantalla. Cambia solo cuando se usa o caduca. */
    @Synchronized
    fun shownTicket(): Ticket {
        val current = shown?.takeIf { it.code in valid && it.expiresAtMs - now() > RENEW_BEFORE_MS }
        return current ?: issue().also { shown = it }
    }

    /** Un código aparte, para un teléfono que se acaba de conectar por USB. */
    @Synchronized
    fun issue(): Ticket {
        valid.values.removeAll { it.expiresAtMs <= now() }
        return Ticket(newCode(), now() + LIFETIME_MS).also { valid[it.code] = it }
    }

    /** Verdadero si el código servía. Después de esto ya no sirve. */
    @Synchronized
    fun redeem(code: String): Boolean = (valid.remove(code)?.expiresAtMs ?: 0) > now()

    private companion object {
        const val LIFETIME_MS = 5 * 60_000L
        const val RENEW_BEFORE_MS = 30_000L
    }
}
