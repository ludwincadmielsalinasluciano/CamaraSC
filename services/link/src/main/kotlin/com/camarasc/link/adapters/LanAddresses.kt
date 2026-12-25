package com.camarasc.link.adapters

import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.SocketException

data class LanAddress(
    val ip: String,
    val label: String,
)

object LanAddresses {
    private const val PRIVATE_POINTS = 2
    private const val PHYSICAL_POINTS = 3
    private val virtual =
        Regex(
            "vpn|virtual|vmware|vbox|hyper-v|vethernet|wsl|tap-|tunnel|tailscale|zerotier|wireguard|mcafee|bluetooth",
            RegexOption.IGNORE_CASE,
        )

    /** Direcciones donde un teléfono puede encontrar esta PC, la más probable primero. */
    fun list(): List<LanAddress> =
        try {
            NetworkInterface
                .getNetworkInterfaces()
                .asSequence()
                .filter { it.isUp && !it.isLoopback && !it.isPointToPoint }
                .flatMap { card -> card.usableAddresses().map { card to it } }
                .sortedByDescending { (card, address) -> score(card, address) }
                .map { (card, address) -> LanAddress(address.hostAddress, card.displayName.orEmpty()) }
                .toList()
        } catch (_: SocketException) {
            emptyList()
        }

    private fun NetworkInterface.usableAddresses() =
        inetAddresses.asSequence().filterIsInstance<Inet4Address>().filter { !it.isLinkLocalAddress && !it.isLoopbackAddress }

    private fun score(
        card: NetworkInterface,
        address: Inet4Address,
    ): Int {
        val isVirtual = virtual.containsMatchIn(card.displayName.orEmpty())
        return (if (address.isSiteLocalAddress) PRIVATE_POINTS else 0) + (if (isVirtual) 0 else PHYSICAL_POINTS)
    }
}
