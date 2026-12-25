package com.camarasc.control.domain

import com.camarasc.contracts.ControlMessage
import com.camarasc.contracts.OutputSettings
import com.camarasc.contracts.Role
import com.camarasc.contracts.ViewSettings

private const val FULL_TURN = 360
private const val QUARTER_TURN = 90
private const val MAX_ZOOM = 8f
private const val MIN_SIDE = 160
private const val MAX_SIDE = 3840

/** El estado que sigue después de un mensaje. Función pura: aquí están todas las reglas. */
fun ControlState.after(message: ControlMessage): ControlState =
    when (message) {
        is ControlMessage.SetView -> choose { copy(view = message.view.withinLimits()) }
        is ControlMessage.SetOutput -> choose { copy(output = message.output.withinLimits()) }
        is ControlMessage.SetCamera ->
            ifKnown(
                message.phoneId,
            ) { choose { copy(cameras = cameras + (message.phoneId to message.settings)) } }
        is ControlMessage.SelectSource -> ifKnown(message.phoneId) { choose { copy(phone = message.phoneId) } }
        is ControlMessage.ForgetPhone -> ifKnown(message.phoneId) { forget(message.phoneId) }
        is ControlMessage.LinkReport -> withPhonesOf(message)
        is ControlMessage.EngineReport -> copy(engine = message.engine)
        is ControlMessage.Shutdown -> copy(closing = true)
        is ControlMessage.Hello, is ControlMessage.State -> this
    }

/** Un informe solo vale si viene del servicio que lo mide. */
fun Role.maySend(message: ControlMessage): Boolean =
    when (message) {
        is ControlMessage.LinkReport -> this == Role.LINK
        is ControlMessage.EngineReport -> this == Role.ENGINE
        else -> true
    }

private fun ControlState.choose(change: UserChoices.() -> UserChoices) = copy(choices = choices.change())

private fun ControlState.setCamera(message: ControlMessage.SetCamera) =
    choose { copy(cameras = cameras + (message.phoneId to message.settings)) }

private fun ControlState.ifKnown(
    phoneId: String,
    change: ControlState.() -> ControlState,
) = if (phones.any { it.id == phoneId }) change() else this

private fun ControlState.forget(phoneId: String) =
    choose { copy(cameras = cameras - phoneId, phone = phone.takeIf { it != phoneId }) }
        .copy(forgotten = forgotten + phoneId)

/** Cuando `link` deja de informar un teléfono olvidado, ya no hace falta pedírselo. */
private fun ControlState.withPhonesOf(report: ControlMessage.LinkReport) =
    copy(
        phones = report.phones,
        pairing = report.pairing,
        forgotten = forgotten intersect report.phones.map { it.id }.toSet(),
    )

private fun ViewSettings.withinLimits() =
    copy(
        rotation = rotation.mod(FULL_TURN) / QUARTER_TURN * QUARTER_TURN,
        zoom = zoom.coerceIn(1f, MAX_ZOOM),
        panX = panX.coerceIn(-1f, 1f),
        panY = panY.coerceIn(-1f, 1f),
    )

/** El video necesita medidas pares. */
private fun OutputSettings.withinLimits() = copy(width = width.toEvenSide(), height = height.toEvenSide())

private fun Int.toEvenSide() = coerceIn(MIN_SIDE, MAX_SIDE) / 2 * 2
