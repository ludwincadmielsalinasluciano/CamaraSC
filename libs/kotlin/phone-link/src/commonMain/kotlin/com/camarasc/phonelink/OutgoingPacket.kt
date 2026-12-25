package com.camarasc.phonelink

import com.camarasc.contracts.PacketType

class OutgoingPacket(
    val type: PacketType,
    val payload: ByteArray,
    val timeUs: Long = 0,
    val keyframe: Boolean = false,
)
