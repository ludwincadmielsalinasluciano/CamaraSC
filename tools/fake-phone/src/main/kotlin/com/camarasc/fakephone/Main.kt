package com.camarasc.fakephone

import com.camarasc.contracts.AppState
import com.camarasc.contracts.PairingUri
import com.camarasc.contracts.Role
import com.camarasc.servicekit.ControlClient
import com.camarasc.servicekit.DataFolder
import java.util.concurrent.CompletableFuture

private const val REPORT_EVERY_MS = 5_000L
private const val LOOK_EVERY_MS = 100L

/** Conecta un teléfono simulado al CamaraSC que esté abierto en esta PC, hasta que se interrumpa con Ctrl+C. */
fun main() {
    val invitation = CompletableFuture<PairingUri>()
    var latest = AppState()
    val listener =
        object : ControlClient.Listener {
            override fun onState(state: AppState) {
                latest = state
                val uri = state.pairing?.run { invitations.firstOrNull()?.uri } ?: return
                PairingUri.parse(uri)?.let(invitation::complete)
            }
        }
    println("Buscando CamaraSC en esta PC…")
    val control = ControlClient(DataFolder.current(), Role.STUDIO, listener)
    val phone = FakePhone(invitation.join())
    Runtime.getRuntime().addShutdownHook(
        Thread {
            phone.close()
            control.close()
        },
    )
    println("Transmitiendo. Ctrl+C para terminar.")
    var dropped = 0
    while (true) {
        repeat((REPORT_EVERY_MS / LOOK_EVERY_MS).toInt()) {
            Thread.sleep(LOOK_EVERY_MS)
            dropped = maxOf(dropped, latest.engine?.dropped ?: 0)
        }
        latest.engine?.run { println("%.1f cuadros/s, retraso %.1f ms, perdidos en un informe: %d".format(fps, latencyMs, dropped)) }
    }
}
