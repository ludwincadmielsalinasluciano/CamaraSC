package com.camarasc.control.adapters

import com.camarasc.contracts.ControlMessage
import com.camarasc.contracts.Role
import com.camarasc.contracts.parseControlMessage
import com.camarasc.contracts.toJson
import org.java_websocket.WebSocket
import org.java_websocket.drafts.Draft
import org.java_websocket.exceptions.InvalidDataException
import org.java_websocket.framing.CloseFrame
import org.java_websocket.handshake.ClientHandshake
import org.java_websocket.handshake.ServerHandshakeBuilder
import org.java_websocket.server.WebSocketServer
import java.net.InetAddress
import java.net.InetSocketAddress
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** La puerta de `control`: solo dentro de la PC y solo con la clave de este arranque. */
class WebSocketApi(
    token: String,
    private val listener: Listener,
) : WebSocketServer(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 1) {
    interface Listener {
        fun onMessage(
            from: Role,
            message: ControlMessage,
        )

        /** Lo primero que recibe quien llega. */
        fun greeting(): ControlMessage.State
    }

    private val expectedPath = "/?token=$token".toByteArray()
    private val ready = CountDownLatch(1)

    init {
        isTcpNoDelay = true
        isDaemon = true
        connectionLostTimeout = 0
    }

    /** Abre la puerta y dice en qué puerto quedó. */
    fun open(): Int {
        start()
        check(ready.await(START_TIMEOUT_S, TimeUnit.SECONDS)) { "No se pudo abrir el puerto local" }
        return port
    }

    override fun onStart() = ready.countDown()

    override fun onWebsocketHandshakeReceivedAsServer(
        connection: WebSocket,
        draft: Draft,
        request: ClientHandshake,
    ): ServerHandshakeBuilder {
        val rightToken = MessageDigest.isEqual(request.resourceDescriptor.toByteArray(), expectedPath)
        // Los navegadores siempre mandan Origin: así una página web no puede ni intentarlo.
        if (!rightToken || request.hasFieldValue("Origin")) throw InvalidDataException(CloseFrame.POLICY_VALIDATION)
        return super.onWebsocketHandshakeReceivedAsServer(connection, draft, request)
    }

    override fun onMessage(
        connection: WebSocket,
        text: String,
    ) {
        val message = parseControlMessage(text) ?: return
        val role = connection.getAttachment<Role?>()
        when {
            message is ControlMessage.Hello -> {
                connection.setAttachment(message.role)
                connection.send(listener.greeting().toJson())
            }
            role != null -> listener.onMessage(role, message)
        }
    }

    fun publish(state: ControlMessage.State) = broadcast(state.toJson(), connections.filter { it.getAttachment<Role?>() != null })

    override fun onOpen(
        connection: WebSocket,
        handshake: ClientHandshake,
    ) = Unit

    override fun onClose(
        connection: WebSocket,
        code: Int,
        reason: String,
        remote: Boolean,
    ) = Unit

    override fun onError(
        connection: WebSocket?,
        problem: Exception,
    ) = Unit

    private companion object {
        const val START_TIMEOUT_S = 5L
    }
}
