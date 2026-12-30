package com.camarasc.link

import com.camarasc.contracts.AppState
import com.camarasc.contracts.CameraDescription
import com.camarasc.contracts.CameraSettings
import com.camarasc.contracts.Capabilities
import com.camarasc.contracts.ControlMessage
import com.camarasc.contracts.PacketHeader
import com.camarasc.contracts.PacketType
import com.camarasc.contracts.PairingUri
import com.camarasc.contracts.PhoneMessage
import com.camarasc.contracts.Rejection
import com.camarasc.contracts.Transport
import com.camarasc.contracts.VideoCodec
import com.camarasc.contracts.VideoConfig
import com.camarasc.contracts.getLong
import com.camarasc.link.adapters.TlsIdentity
import com.camarasc.link.app.LinkService
import com.camarasc.link.app.PhoneServer
import com.camarasc.link.app.UsbInviter
import com.camarasc.link.domain.PairingDesk
import com.camarasc.link.domain.PhoneBook
import com.camarasc.link.ports.MediaSink
import com.camarasc.link.ports.UsbPhones
import com.camarasc.phonelink.CableBell
import com.camarasc.phonelink.Computer
import com.camarasc.phonelink.PhoneSession
import com.camarasc.phonelink.SessionEnd
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.logging.Logger
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** El mismo código que usa el teléfono, contra el `link` de verdad: cifrado, emparejado y con video. */
class PhoneToLinkTest {
    private class Received : MediaSink {
        val packets = CopyOnWriteArrayList<ByteArray>()

        override fun send(
            bytes: ByteArray,
            length: Int,
        ) {
            packets += bytes.copyOf(length)
        }

        fun last(type: PacketType) = packets.findLast { it[0] == type.code }

        fun headerOf(type: PacketType) = last(type)?.let(PacketHeader::read)
    }

    private inner class FakePhone(
        code: String? = null,
        key: String? = null,
        pin: String = identity.fingerprint,
        id: String = "a34",
    ) : PhoneSession.Listener {
        val welcome = CompletableFuture<PhoneMessage.Welcome>()
        val end = CompletableFuture<SessionEnd>()
        val cameras = CopyOnWriteArrayList<CameraSettings>()

        @Volatile var keyframesWanted = 0
        val session =
            PhoneSession(Computer("127.0.0.1", server.localPort, pin), PhoneMessage.Hello(id, "Galaxy A34", "0.1.0", 1, code, key), this)

        init {
            thread(isDaemon = true) { end.complete(session.run()) }
        }

        override fun onWelcome(welcome: PhoneMessage.Welcome) {
            this.welcome.complete(welcome)
        }

        override fun onCamera(settings: CameraSettings) {
            cameras += settings
        }

        override fun onKeyframeWanted() {
            keyframesWanted++
        }

        override fun onBitrate(kbps: Int) = Unit

        fun awaitWelcome(): PhoneMessage.Welcome = welcome.get(5, TimeUnit.SECONDS)

        fun awaitEnd(): SessionEnd = end.get(10, TimeUnit.SECONDS)
    }

    private val folder = Files.createTempDirectory("camarasc-link")
    private val identity = TlsIdentity.loadOrCreate(folder.resolve("identity.p12"))
    private val desk = PairingDesk(System::currentTimeMillis) { UUID.randomUUID().toString() }
    private val book = PhoneBook(emptyList(), desk, { UUID.randomUUID().toString() }) { }
    private val engine = Received()
    private val server = identity.openServer(InetAddress.getLoopbackAddress(), 0)
    private val log = Logger.getAnonymousLogger()

    @Volatile private var report: ControlMessage.LinkReport? = null
    private val service = LinkService(book, desk, identity.fingerprint, server.localPort, engine, log) { report = it }
    private val invited = CopyOnWriteArrayList<Pair<String, String>>()
    private val cable =
        object : UsbPhones {
            override var present = emptySet<String>()

            override fun invite(
                serial: String,
                port: Int,
                invitation: String,
            ) {
                invited += serial to PairingUri.parse(invitation)!!.code
            }
        }

    @Volatile private var nowMs = 1_000_000L
    private val inviter = UsbInviter(service, server.localPort) { nowMs }.also { it.use(cable) }
    private val phones =
        PhoneServer(server, book, "PC de prueba", { listOf("192.168.1.20") }, log, inviter::onKnock, service::serve).also { it.start() }

    private fun eventually(condition: () -> Boolean) {
        val deadline = System.nanoTime() + 5_000_000_000
        while (!condition() && System.nanoTime() < deadline) Thread.sleep(5)
        assertTrue(condition(), "No pasó a tiempo")
    }

    @AfterTest
    fun cerrar() {
        phones.close()
        folder.toFile().deleteRecursively()
    }

    @Test
    fun `el video llega al motor igual que salió, marcado con su teléfono`() {
        val phone = FakePhone(code = desk.issue().code)
        assertEquals("PC de prueba" to listOf("192.168.1.20"), phone.awaitWelcome().let { it.computerName to it.addresses })
        phone.session.send(VideoConfig(VideoCodec.H264, 90, 1920, 1080, byteArrayOf(1, 2)))
        val frame = ByteArray(300_000) { it.toByte() }
        phone.session.sendVideo(frame, timeUs = 123, keyframe = true)
        eventually { engine.last(PacketType.VIDEO_FRAME) != null }
        val header = assertNotNull(engine.headerOf(PacketType.VIDEO_FRAME))
        val source = report!!.phones.single().source
        assertEquals(PacketHeader(PacketType.VIDEO_FRAME, frame.size, 123, keyframe = true, source = source), header)
        assertContentEquals(frame, engine.last(PacketType.VIDEO_FRAME)!!.copyOfRange(16, 16 + frame.size))

        engine.packets.clear()
        service.introducePhones()
        assertNotNull(engine.last(PacketType.VIDEO_CONFIG), "Un motor recién abierto necesita la descripción del video")
        eventually { phone.keyframesWanted == 1 }
        phone.session.close()
        eventually { engine.headerOf(PacketType.SOURCE_GONE)?.source == source }
        eventually { report!!.phones.single().let { !it.connected && it.transport == null } }
    }

    @Test
    fun `los relojes se ponen de acuerdo`() {
        val phone = FakePhone(code = desk.issue().code)
        phone.awaitWelcome()
        // En esta prueba los dos usan el mismo reloj: la diferencia debe ser casi cero. Con la PC ocupada, las primeras
        // respuestas pueden tardar; como en la vida real, se sigue preguntando hasta que una vuelva rápido.
        eventually {
            service.pingAll()
            Thread.sleep(20)
            engine.last(PacketType.CLOCK)?.let { abs(it.getLong(16)) < 5_000 } == true
        }
        phone.session.close()
    }

    @Test
    fun `los ajustes llegan una vez, cuando el teléfono ya dijo qué puede hacer`() {
        val phone = FakePhone(code = desk.issue().code)
        phone.awaitWelcome()
        val settings = CameraSettings(cameraId = "0", zoom = 2f)
        val state = AppState(activePhone = "a34", cameras = mapOf("a34" to settings))
        service.follow(state)
        assertTrue(phone.cameras.isEmpty())
        phone.session.send(PhoneMessage.Describe(Capabilities(listOf(CameraDescription("0", "Principal", maxZoom = 8f)))))
        eventually { phone.cameras.isNotEmpty() }
        service.follow(state)
        service.follow(state.copy(cameras = mapOf("a34" to settings.copy(torch = true))))
        eventually { phone.cameras.size == 2 }
        assertEquals(listOf(false, true), phone.cameras.map { it.torch })
        assertEquals(Transport.USB, report!!.phones.single().transport)
        phone.session.close()
    }

    @Test
    fun `solo entra quien está emparejado y olvidar lo saca`() {
        assertEquals(SessionEnd.Rejected(Rejection.CODE_EXPIRED), FakePhone(code = "malo").awaitEnd())
        val code = desk.issue().code
        val phone = FakePhone(code = code)
        val key = phone.awaitWelcome().key
        assertEquals(SessionEnd.Rejected(Rejection.CODE_EXPIRED), FakePhone(code = code, id = "otro").awaitEnd())

        val again = FakePhone(key = key)
        assertEquals(null, again.awaitWelcome().key)
        assertIs<SessionEnd.Lost>(phone.awaitEnd(), "La conexión nueva reemplaza a la anterior")
        service.follow(AppState(forgotten = setOf("a34")))
        assertIs<SessionEnd.Lost>(again.awaitEnd())
        assertEquals(SessionEnd.Rejected(Rejection.NOT_PAIRED), FakePhone(key = key).awaitEnd())
        assertTrue(report!!.phones.isEmpty())
    }

    @Test
    fun `el teléfono no le habla a una PC que no es la suya`() {
        val end = FakePhone(code = desk.issue().code, pin = "00".repeat(32)).awaitEnd()
        assertEquals(SessionEnd.Stranger, end)
        assertTrue(book.all().isEmpty())
    }

    @Test
    fun `un teléfono sin PC toca por el cable y recibe otra invitación`() {
        cable.present = setOf("A34")
        inviter.onPlugged("A34")
        val phone = FakePhone(code = invited.single().second)
        phone.awaitWelcome()
        eventually { service.codesInUse().isNotEmpty() }

        // Mientras siga conectado no se le molesta: otra invitación le cortaría la imagen.
        nowMs += 10_000
        assertTrue(CableBell.ring(server.localPort))
        cable.present = setOf("A34", "G82")
        assertTrue(CableBell.ring(server.localPort))
        eventually { invited.size == 2 }
        assertEquals("G82", invited.last().first)

        service.follow(AppState(forgotten = setOf("a34")))
        phone.awaitEnd()
        cable.present = setOf("A34")
        nowMs += 10_000
        repeat(3) { assertTrue(CableBell.ring(server.localPort)) }
        eventually { invited.size == 3 }
        Thread.sleep(100)
        assertEquals(listOf("A34", "G82", "A34"), invited.map { it.first }, "Tocar varias veces seguidas invita una sola vez")
        FakePhone(code = invited.last().second).also { it.awaitWelcome() }.session.close()
    }

    @Test
    fun `si no hay una PC del otro lado del cable, tocar no hace nada`() {
        val nobody = ServerSocket(0).use { it.localPort }
        assertFalse(CableBell.ring(nobody))
    }

    @Test
    fun `la identidad de la PC se conserva`() {
        assertEquals(identity.fingerprint, TlsIdentity.loadOrCreate(folder.resolve("identity.p12")).fingerprint)
    }
}
