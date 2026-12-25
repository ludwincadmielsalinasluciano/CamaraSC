package com.camarasc.contracts

import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Los ejemplos de contracts/examples son la prueba de que todos hablan igual. El motor lee los mismos. */
class ContractExamplesTest {
    private val examples = File(System.getProperty("camarasc.examples"))

    @Test
    fun `cada mensaje de control tiene su ejemplo y se entiende completo`() =
        check("control", ControlMessage.serializer()) { parseControlMessage(it)?.toJson() }

    @Test
    fun `cada mensaje del teléfono tiene su ejemplo y se entiende completo`() =
        check("phone", PhoneMessage.serializer()) { parsePhoneMessage(it)?.toJson() }

    @Test
    fun `un mensaje de otra versión o roto se ignora`() {
        assertEquals(null, parseControlMessage("""{"type":"algo.nuevo"}"""))
        assertEquals(null, parsePhoneMessage("{"))
        val withNewField = """{"type":"source.select","phoneId":"a","nuevo":1}"""
        assertEquals(ControlMessage.SelectSource("a"), parseControlMessage(withNewField))
    }

    private fun check(
        folder: String,
        serializer: DeserializationStrategy<*>,
        roundTrip: (String) -> String?,
    ) {
        val files = File(examples, folder).listFiles().orEmpty().associateBy { it.nameWithoutExtension }
        val subclasses = serializer.descriptor.getElementDescriptor(1)
        val names = (0 until subclasses.elementsCount).map(subclasses::getElementName).toSet()
        assertEquals(names, files.keys)
        for ((name, file) in files) {
            val again = assertNotNull(roundTrip(file.readText()), "No se entiende $name")
            assertContains(Json.parseToJsonElement(again), Json.parseToJsonElement(file.readText()), name)
        }
    }

    /** Todo lo del ejemplo sigue ahí. Pueden sobrar campos: los que toman su valor de fábrica. */
    private fun assertContains(
        actual: JsonElement?,
        expected: JsonElement,
        path: String,
    ) {
        when (expected) {
            is JsonObject -> expected.forEach { (key, value) -> assertContains((actual as JsonObject)[key], value, "$path.$key") }
            is JsonArray -> expected.forEachIndexed { i, value -> assertContains((actual as JsonArray)[i], value, "$path[$i]") }
            is JsonNull -> assertTrue(actual == null || actual is JsonNull, path)
            is JsonPrimitive -> assertEquals(expected.comparable(), (actual as? JsonPrimitive)?.comparable(), path)
        }
    }

    private fun JsonPrimitive.comparable(): Any = if (isString) content else doubleOrNull ?: content
}
