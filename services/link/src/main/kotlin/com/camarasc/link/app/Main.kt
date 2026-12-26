package com.camarasc.link.app

import com.camarasc.contracts.AppState
import com.camarasc.contracts.Role
import com.camarasc.link.adapters.AdbClient
import com.camarasc.link.adapters.AdbServer
import com.camarasc.link.adapters.AdbUsbPhones
import com.camarasc.link.adapters.EnginePipe
import com.camarasc.link.adapters.FilePhoneStore
import com.camarasc.link.adapters.LanAddresses
import com.camarasc.link.adapters.TlsIdentity
import com.camarasc.link.domain.PairingDesk
import com.camarasc.link.domain.PhoneBook
import com.camarasc.servicekit.ControlClient
import com.camarasc.servicekit.DataFolder
import com.camarasc.servicekit.ServiceLog
import java.net.InetAddress
import java.nio.file.Path
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.logging.Logger

private const val PHONE_PORT = 9960
private const val ENGINE_PIPE = """\\.\pipe\CamaraSC.Media"""
private const val TICK_MS = 250L
private const val TICKS_PER_SECOND = 4
private const val SECRET_BYTES = 16

/** Por dónde escuchar a los teléfonos. Las pruebas usan solo la propia PC, para no pedir permiso al firewall. */
private fun listenAddress(): InetAddress = InetAddress.getByName(System.getenv("CAMARASC_LISTEN") ?: "0.0.0.0")

/** Las pruebas no usan el cable: invitarían al teléfono de verdad que esté conectado. */
private fun usesCable() = System.getenv("CAMARASC_USB") != "no"

private fun inviteByCable(
    service: LinkService,
    adb: AdbServer,
    log: Logger,
): AdbUsbPhones {
    val inviter = UsbInviter(service, PHONE_PORT)
    return AdbUsbPhones(AdbClient(), adb, log, inviter::onPlugged).also(inviter::use)
}

private fun newSecret(): String =
    Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(SECRET_BYTES).also(SecureRandom()::nextBytes))

/** Abre `link` y se queda hasta que `control` cierre todo o desaparezca. */
fun runLink(nativeFolder: Path?) {
    val folder = DataFolder.current()
    val log = ServiceLog.open(folder, "link")
    val identity = TlsIdentity.loadOrCreate(folder.identityFile)
    val store = FilePhoneStore(folder.phonesFile)
    val desk = PairingDesk(System::currentTimeMillis, ::newSecret)
    val book = PhoneBook(store.load(), desk, ::newSecret, store::save)
    val closing = CountDownLatch(1)

    lateinit var service: LinkService
    lateinit var control: ControlClient
    val pipe = EnginePipe(ENGINE_PIPE) { service.introducePhones() }
    service = LinkService(book, desk, identity.fingerprint, PHONE_PORT, pipe, log) { control.send(it) }
    val listener =
        object : ControlClient.Listener {
            override fun onState(state: AppState) = if (state.closing) closing.countDown() else service.follow(state)

            override fun onConnected() = service.sendReport()
        }
    control = ControlClient(folder, Role.LINK, listener)

    val doorway = identity.openServer(listenAddress(), PHONE_PORT)
    val server = PhoneServer(doorway, book, computerName(), { LanAddresses.list().map { it.ip } }, log, service::serve)
    server.start()
    val adb = AdbServer(AdbServer.findProgram(nativeFolder), folder.adbOwnership, log)
    val usbPhones = if (usesCable()) inviteByCable(service, adb, log) else null
    val ticker = startTicker(service, pipe, control, closing)

    closing.await()
    ticker.shutdownNow()
    // El puerto se suelta después de cerrar adb: así el próximo `link` no alcanza a usar un adb que ya se va.
    listOfNotNull(usbPhones, server, control, pipe).forEach(AutoCloseable::close)
}

private fun startTicker(
    service: LinkService,
    pipe: EnginePipe,
    control: ControlClient,
    closing: CountDownLatch,
) = Executors.newSingleThreadScheduledExecutor { Thread(it, "ticker").apply { isDaemon = true } }.also { ticker ->
    var ticks = 0
    ticker.scheduleAtFixedRate({
        pipe.keepConnected()
        if (ticks++ % TICKS_PER_SECOND == 0) {
            service.pingAll()
            service.sendReport()
        }
        if (control.isOrphan) closing.countDown()
    }, 0, TICK_MS, TimeUnit.MILLISECONDS)
}

private fun computerName() = System.getenv("COMPUTERNAME") ?: "PC"
