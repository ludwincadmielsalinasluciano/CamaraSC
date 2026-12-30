package com.camarasc.phonelink

import java.io.IOException
import java.net.InetSocketAddress
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager

/** Contestó una PC, pero no es con la que se emparejó el teléfono. */
class StrangerException(
    cause: IOException,
) : IOException(cause)

/** Conexión cifrada que solo acepta a la PC con la que el teléfono se emparejó. */
object PinnedTls {
    private const val CONNECT_TIMEOUT_MS = 4_000
    private const val HANDSHAKE_TIMEOUT_MS = 8_000

    /** Poco margen a propósito: lo que se junta aquí es retraso que no se puede tirar. */
    private const val SEND_BUFFER_BYTES = 128 * 1024

    fun connect(
        host: String,
        port: Int,
        pin: String,
    ): SSLSocket {
        val expected = PinnedCertificate(pin)
        try {
            return open(host, port, expected)
        } catch (problem: IOException) {
            throw if (expected.metStranger) StrangerException(problem) else problem
        }
    }

    /** Cifrada pero sin saber con quién. Solo sirve para mandar lo que cualquiera puede oír. */
    fun connectToAnyone(
        host: String,
        port: Int,
    ): SSLSocket = open(host, port, AnyCertificate())

    private fun open(
        host: String,
        port: Int,
        accepts: X509TrustManager,
    ): SSLSocket {
        val context = SSLContext.getInstance("TLS").apply { init(null, arrayOf(accepts), null) }
        val socket = context.socketFactory.createSocket() as SSLSocket
        try {
            socket.tcpNoDelay = true
            socket.sendBufferSize = SEND_BUFFER_BYTES
            socket.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MS)
            socket.enabledProtocols = modernProtocols(socket.supportedProtocols)
            socket.soTimeout = HANDSHAKE_TIMEOUT_MS
            socket.startHandshake()
            return socket
        } catch (problem: IOException) {
            socket.close()
            throw problem
        }
    }

    /** Android 9 y anteriores no tienen TLS 1.3. */
    fun modernProtocols(supported: Array<String>): Array<String> = listOf("TLSv1.3", "TLSv1.2").filter { it in supported }.toTypedArray()

    fun fingerprint(certificate: X509Certificate): String =
        MessageDigest.getInstance("SHA-256").digest(certificate.encoded).joinToString("") { "%02x".format(it) }

    /** El certificado lo hizo la PC, así que lo que cuenta es que sea exactamente ese. */
    private class PinnedCertificate(
        private val pin: String,
    ) : ServerOnly() {
        @Volatile var metStranger = false
            private set

        override fun checkServerTrusted(
            chain: Array<X509Certificate>,
            authType: String,
        ) {
            val actual = fingerprint(chain.first())
            if (MessageDigest.isEqual(actual.toByteArray(), pin.lowercase().toByteArray())) return
            metStranger = true
            throw CertificateException("Esta no es la PC con la que se emparejó el teléfono")
        }
    }

    private class AnyCertificate : ServerOnly() {
        override fun checkServerTrusted(
            chain: Array<X509Certificate>,
            authType: String,
        ) = Unit
    }

    private abstract class ServerOnly : X509TrustManager {
        override fun checkClientTrusted(
            chain: Array<X509Certificate>,
            authType: String,
        ): Unit = throw CertificateException("Aquí solo se comprueba a la PC")

        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }
}
