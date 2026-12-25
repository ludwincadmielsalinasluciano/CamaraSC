package com.camarasc.link.adapters

import com.camarasc.phonelink.PinnedTls
import com.camarasc.servicekit.writeSafely
import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.net.InetAddress
import java.nio.file.Files
import java.nio.file.Path
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.time.ZoneOffset
import java.time.ZonedDateTime
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket

/** La identidad de esta PC: un certificado propio que se crea una vez y los teléfonos recuerdan. */
class TlsIdentity private constructor(
    private val keys: KeyStore,
) {
    val fingerprint: String = PinnedTls.fingerprint(keys.getCertificate(ALIAS) as X509Certificate)

    fun openServer(
        address: InetAddress,
        port: Int,
    ): SSLServerSocket {
        val managers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(keys, PASSWORD) }
        val context = SSLContext.getInstance("TLS").apply { init(managers.keyManagers, null, null) }
        val server = context.serverSocketFactory.createServerSocket(port, PENDING_CONNECTIONS, address) as SSLServerSocket
        server.enabledProtocols = PinnedTls.modernProtocols(server.supportedProtocols)
        return server
    }

    companion object {
        private const val ALIAS = "camarasc"
        private const val PENDING_CONNECTIONS = 8
        private const val VALID_YEARS = 20L
        private const val SERIAL_BITS = 120
        private const val EC_SHA256 = "1.2.840.10045.4.3.2"
        private const val COMMON_NAME = "2.5.4.3"

        /** El formato exige una clave, pero quien protege el archivo es la cuenta de Windows. */
        private val PASSWORD = "camarasc".toCharArray()

        fun loadOrCreate(file: Path): TlsIdentity {
            val keys = KeyStore.getInstance("PKCS12")
            if (Files.exists(file)) {
                Files.newInputStream(file).use { keys.load(it, PASSWORD) }
            } else {
                keys.load(null, null)
                val pair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
                keys.setKeyEntry(ALIAS, pair.private, PASSWORD, arrayOf(certificateFor(pair)))
                file.writeSafely(ByteArrayOutputStream().also { keys.store(it, PASSWORD) }.toByteArray())
            }
            return TlsIdentity(keys)
        }

        private fun certificateFor(pair: KeyPair): X509Certificate {
            val algorithm = Der.sequence(Der.objectId(EC_SHA256))
            val name = Der.sequence(Der.set(Der.sequence(Der.objectId(COMMON_NAME), Der.text("CamaraSC"))))
            val yesterday = ZonedDateTime.now(ZoneOffset.UTC).minusDays(1)
            val content =
                Der.sequence(
                    Der.version(Der.integer(BigInteger.TWO)),
                    Der.integer(BigInteger(SERIAL_BITS, SecureRandom()).add(BigInteger.ONE)),
                    algorithm,
                    name,
                    Der.sequence(Der.time(yesterday), Der.time(yesterday.plusYears(VALID_YEARS))),
                    name,
                    pair.public.encoded,
                )
            val signer = Signature.getInstance("SHA256withECDSA").apply { initSign(pair.private) }
            val signature = signer.run { update(content).let { sign() } }
            val certificate = Der.sequence(content, algorithm, Der.bits(signature))
            return CertificateFactory.getInstance("X.509").generateCertificate(certificate.inputStream()) as X509Certificate
        }
    }
}
