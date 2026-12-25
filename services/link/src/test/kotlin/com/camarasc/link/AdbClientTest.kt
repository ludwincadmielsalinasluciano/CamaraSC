package com.camarasc.link

import com.camarasc.link.adapters.AdbClient
import java.io.Closeable
import java.io.DataInputStream
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Un servidor de adb de mentira que habla su protocolo. */
class AdbClientTest {
    private val requests = CopyOnWriteArrayList<String>()
    private val server = ServerSocket(0, 5, InetAddress.getLoopbackAddress())
    private val adb = AdbClient(server.localPort)

    init {
        thread(isDaemon = true) {
            while (!server.isClosed) {
                val client = runCatching { server.accept() }.getOrNull() ?: break
                thread(isDaemon = true) { runCatching { client.use(::answer) } }
            }
        }
    }

    private fun block(text: String) = "%04x".format(text.length) + text

    private fun devices(vararg list: Pair<String, String>) = block(list.joinToString("") { (serial, state) -> "$serial\t$state\n" })

    private fun answer(client: Socket) {
        val input = DataInputStream(client.getInputStream())

        fun reply(text: String) = client.getOutputStream().write(text.toByteArray())
        while (true) {
            val size = String(ByteArray(4).also(input::readFully)).toInt(16)
            val request = String(ByteArray(size).also(input::readFully)).also(requests::add)
            when {
                request == "host:track-devices" -> {
                    reply("OKAY" + devices("R5C" to "unauthorized") + devices("R5C" to "device", "X" to "offline"))
                    return
                }
                request == "host:transport:NO" -> reply("FAIL" + block("device 'NO' not found"))
                request.startsWith("reverse:") -> reply("OKAYOKAY")
                request.startsWith("shell:") -> return reply("OKAY" + "package:/data/app\n")
                else -> reply("OKAY")
            }
        }
    }

    @AfterTest
    fun `cerrar el servidor`() = server.close()

    @Test
    fun `solo cuentan los teléfonos que ya dieron permiso`() {
        val seen = mutableListOf<Set<String>>()
        var handle: Closeable? = null
        assertFailsWith<IOException> { adb.trackDevices({ handle = it }) { seen += it } }
        assertEquals(listOf(emptySet(), setOf("R5C")), seen)
        assertTrue(handle != null)
    }

    @Test
    fun `abre el camino por USB y ejecuta en el teléfono`() {
        adb.reverse("R5C", 9960)
        assertEquals("package:/data/app\n", adb.shell("R5C", "pm path com.camarasc"))
        val expected = listOf("host:transport:R5C", "reverse:forward:tcp:9960;tcp:9960", "host:transport:R5C", "shell:pm path com.camarasc")
        assertEquals(expected, requests.toList())
    }

    @Test
    fun `explica los errores de adb y nota si no está abierto`() {
        val problem = assertFailsWith<IOException> { adb.shell("NO", "ls") }
        assertTrue(problem.message!!.contains("not found"))
        assertTrue(adb.isRunning())
        server.close()
        assertFalse(adb.isRunning())
    }
}
