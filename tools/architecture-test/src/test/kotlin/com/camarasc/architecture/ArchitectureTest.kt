package com.camarasc.architecture

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Las reglas de PLAN.md que ningún compilador revisa. Si una falla, el mensaje dice qué archivo y por qué. */
class ArchitectureTest {
    private val root = File(System.getProperty("camarasc.root"))
    private val sources =
        listOf("apps", "services", "adapters", "libs", "tools")
            .flatMap { root.resolve(it).walk().onEnter { folder -> folder.name != "build" } }
            .filter { it.extension in setOf("kt", "cpp", "h") }

    @Test
    fun `las capas solo miran hacia adentro`() {
        val offenders = sources.flatMap { file -> forbiddenFor(file).filter { it in usedLayers(file) }.map { "${file.shown()} usa $it" } }
        assertEquals(emptyList(), offenders)
    }

    @Test
    fun `el dominio no toca archivos, red, procesos ni pantallas`() {
        val outside =
            Regex(
                """^import (java\.(io|net|nio)|javax|android\.|org\.java_websocket)|^#include <(windows|d3d11|winhttp)""",
                RegexOption.MULTILINE,
            )
        assertEquals(emptyList(), sources.filter { it.layer() == "domain" && outside.containsMatchIn(it.readText()) }.map { it.shown() })
    }

    @Test
    fun `los servicios no se importan entre sí`() {
        val offenders =
            sources.filter { it.shown().startsWith("services/") && it.extension == "kt" }.filter { file ->
                val own = file.shown().split('/')[1]
                listOf("control", "link", "studio").filter { it != own }.any { "import com.camarasc.$it." in file.readText() }
            }
        assertEquals(emptyList(), offenders.map { it.shown() })
    }

    @Test
    fun `ningún archivo pasa de 300 líneas`() {
        assertEquals(emptyList(), sources.filter { it.readLines().size > MAX_LINES }.map { it.shown() })
    }

    @Test
    fun `se revisaron los archivos de verdad`() {
        assertTrue(sources.size > 100, "solo se encontraron ${sources.size}")
        assertTrue(sources.count { it.layer() == "domain" } >= 5)
    }

    private fun File.shown() = relativeTo(root).invariantSeparatorsPath

    private fun File.layer() = parentFile.name.takeIf { it in forbidden && "test" !in shown() }

    private fun forbiddenFor(file: File) = forbidden[file.layer()].orEmpty()

    private fun usedLayers(file: File): Set<String> {
        val inKotlin = Regex("""^import com\.camarasc\.\w+\.(\w+)\.""", RegexOption.MULTILINE)
        val inNative = Regex("""^#include "(?:\.\./)?(\w+)/""", RegexOption.MULTILINE)
        return (if (file.extension == "kt") inKotlin else inNative).findAll(file.readText()).map { it.groupValues[1] }.toSet()
    }

    private companion object {
        const val MAX_LINES = 300
        val forbidden =
            mapOf(
                "domain" to setOf("ports", "adapters", "app", "ui"),
                "ports" to setOf("adapters", "app", "ui"),
                "adapters" to setOf("app", "ui"),
            )
    }
}
