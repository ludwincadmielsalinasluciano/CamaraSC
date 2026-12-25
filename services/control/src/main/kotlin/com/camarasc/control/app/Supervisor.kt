package com.camarasc.control.app

import com.camarasc.contracts.ServiceStatus
import com.camarasc.control.domain.RestartPolicy
import com.camarasc.control.ports.RunningService
import com.camarasc.control.ports.ServiceLauncher
import com.camarasc.control.ports.ServiceSpec
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.logging.Logger

/** Mantiene abiertos los servicios: si uno se cae, lo vuelve a abrir. Todo corre en [loop]. */
class Supervisor(
    specs: List<ServiceSpec>,
    private val launcher: ServiceLauncher,
    private val loop: ScheduledExecutorService,
    private val log: Logger,
    private val onChange: (List<ServiceStatus>) -> Unit,
) {
    private class Watched(
        val spec: ServiceSpec,
    ) {
        val policy = RestartPolicy()
        var running: RunningService? = null
        var startedAt = 0L
    }

    private val watched = specs.map(::Watched)
    private var stopping = false

    fun start() = watched.forEach(::launch)

    /** Ya no reabre nada. Espera a que se cierren solos y, si no, los cierra. */
    fun stop(patienceMs: Long) {
        stopping = true
        val running = watched.mapNotNull { it.running }
        val allFinished = CompletableFuture.allOf(*running.map { it.finished.handle { _, _ -> } }.toTypedArray())
        try {
            allFinished.get(patienceMs, TimeUnit.MILLISECONDS)
        } catch (_: TimeoutException) {
            running.filterNot { it.finished.isDone }.forEach(RunningService::kill)
        }
    }

    private fun launch(service: Watched) {
        if (stopping) return
        service.startedAt = System.nanoTime()
        val launched = launcher.launch(service.spec)
        service.running = launched
        log.info("Se abrió ${service.spec.name}")
        launched.finished.whenComplete { exitCode, problem ->
            if (!loop.isShutdown) loop.execute { onFinished(service, problem?.message ?: "código $exitCode") }
        }
        report()
    }

    private fun onFinished(
        service: Watched,
        reason: String,
    ) {
        service.running = null
        if (stopping) return
        val ranForMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - service.startedAt)
        val delayMs = service.policy.delayAfterRunning(ranForMs)
        log.warning("Se cerró ${service.spec.name} ($reason) después de $ranForMs ms; se vuelve a abrir en $delayMs ms")
        loop.schedule({ launch(service) }, delayMs, TimeUnit.MILLISECONDS)
        report()
    }

    private fun report() = onChange(watched.map { ServiceStatus(it.spec.name, it.running != null, it.policy.restarts) })
}
