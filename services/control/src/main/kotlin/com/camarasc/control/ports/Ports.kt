package com.camarasc.control.ports

import com.camarasc.control.domain.UserChoices
import java.util.concurrent.CompletableFuture

interface ChoicesStore {
    fun load(): UserChoices

    fun save(choices: UserChoices)
}

/** Un servicio que `control` abre y cuida. */
data class ServiceSpec(
    val name: String,
    val command: List<String>,
)

interface RunningService {
    /** Se completa con el código de salida cuando el servicio termina. */
    val finished: CompletableFuture<Int>

    fun kill()
}

fun interface ServiceLauncher {
    fun launch(service: ServiceSpec): RunningService
}
