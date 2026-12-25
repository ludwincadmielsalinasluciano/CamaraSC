package com.camarasc.contracts

/** Lo que el teléfono necesita para encontrar la PC y confiar en ella. */
data class PairingUri(
    val host: String,
    val port: Int,
    /** Huella SHA-256 del certificado de la PC, en hexadecimal. */
    val pin: String,
    val code: String,
) {
    override fun toString() = "$PREFIX?v=$PHONE_LINK_VERSION&host=$host&port=$port&pin=$pin&code=$code"

    companion object {
        const val PREFIX = "camarasc://pair"
        private const val PIN_LENGTH = 64
        private const val MAX_PORT = 65_535
        private val safeText = Regex("[A-Za-z0-9._:-]+")

        /** Nulo si el texto no es una invitación válida: el código QR puede ser de cualquier cosa. */
        fun parse(text: String): PairingUri? {
            if (!text.startsWith("$PREFIX?")) return null
            val fields =
                text.substringAfter('?').split('&').associate { it.substringBefore('=') to it.substringAfter('=', "") }
            val port = fields["port"]?.toIntOrNull() ?: 0
            val valid =
                fields["v"] == PHONE_LINK_VERSION.toString() &&
                    port in 1..MAX_PORT &&
                    fields["pin"]?.length == PIN_LENGTH &&
                    listOf("host", "code").all(fields::containsKey) &&
                    fields.values.all(safeText::matches)
            if (!valid) return null
            return PairingUri(fields.getValue("host"), port, fields.getValue("pin"), fields.getValue("code"))
        }
    }
}
