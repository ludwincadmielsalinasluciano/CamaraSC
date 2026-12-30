package com.camarasc.link.adapters

import java.io.Closeable
import java.io.DataInputStream
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

/** Habla con el servidor de adb, el programa de Android que maneja los teléfonos conectados por USB. */
class AdbClient(
    private val port: Int = DEFAULT_PORT,
) {
    fun isRunning(): Boolean =
        try {
            open().use { true }
        } catch (_: IOException) {
            false
        }

    /** Avisa cada vez que cambia la lista de teléfonos listos. Se bloquea hasta que se corte o cierren [handle]. */
    @Throws(IOException::class)
    fun trackDevices(
        handle: (Closeable) -> Unit,
        onChange: (Set<String>) -> Unit,
    ) = open().use { adb ->
        handle(adb)
        adb.ask("host:track-devices")
        while (true) onChange(readySerials(adb.readBlock()))
    }

    /** Lo que el teléfono mande a su propio [port] llega al mismo puerto de esta PC. */
    @Throws(IOException::class)
    fun reverse(
        serial: String,
        port: Int,
    ) = open(ANSWER_TIMEOUT_MS).use { adb ->
        adb.ask("host:transport:$serial")
        adb.ask("reverse:forward:tcp:$port;tcp:$port")
        adb.expectOkay()
    }

    @Throws(IOException::class)
    fun shell(
        serial: String,
        command: String,
    ): String =
        open(ANSWER_TIMEOUT_MS).use { adb ->
            adb.ask("host:transport:$serial")
            adb.ask("shell:$command")
            adb.readAll()
        }

    /** Sin [answerTimeoutMs] espera para siempre: es lo que toca al vigilar, pero no al pedir algo. */
    private fun open(answerTimeoutMs: Int = 0): Connection {
        val address = InetSocketAddress(InetAddress.getLoopbackAddress(), port)
        val socket =
            Socket().apply {
                connect(address, TIMEOUT_MS)
                soTimeout = answerTimeoutMs
            }
        return Connection(socket)
    }

    private class Connection(
        private val socket: Socket,
    ) : Closeable {
        private val input = DataInputStream(socket.getInputStream().buffered())

        fun ask(request: String) {
            val bytes = request.toByteArray()
            socket.getOutputStream().write("%04x".format(bytes.size).toByteArray() + bytes)
            expectOkay()
        }

        fun expectOkay() {
            val answer = readText(WORD)
            if (answer != "OKAY") throw IOException("adb respondió $answer: ${if (answer == "FAIL") readBlock() else ""}")
        }

        fun readBlock(): String = readText(readText(WORD).toIntOrNull(HEX) ?: throw IOException("adb mandó una longitud rara"))

        fun readAll(): String = input.readAllBytes().decodeToString()

        private fun readText(bytes: Int) = ByteArray(bytes).also(input::readFully).decodeToString()

        override fun close() = socket.close()
    }

    private companion object {
        const val DEFAULT_PORT = 5037
        const val TIMEOUT_MS = 1_000

        /** Un teléfono trabado no debe dejar esperando a los demás. */
        const val ANSWER_TIMEOUT_MS = 10_000
        const val WORD = 4
        const val HEX = 16

        /** Cada renglón es "serie<tab>estado". Los que aún no dan permiso dicen "unauthorized". */
        fun readySerials(list: String): Set<String> =
            list
                .lines()
                .map { it.split('\t') }
                .filter { it.size == 2 && it[1] == "device" }
                .map { it[0] }
                .toSet()
    }
}
