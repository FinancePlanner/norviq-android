package org.norviq.core.model.serializers

import java.util.UUID
import kotlinx.serialization.SerializationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.norviq.core.model.NorviqJson

class UppercaseUuidSerializerTest {
    private val upper = "3F2504E0-4F89-11D3-9A0C-0305E82C3301"

    private fun decode(json: String): UUID = NorviqJson.decodeFromString(UppercaseUuidSerializer, json)

    @Test
    fun eitherCaseDecodes() {
        val expected = UUID.fromString(upper)
        assertEquals(expected, decode("\"$upper\""))
        assertEquals(expected, decode("\"${upper.lowercase()}\""))
    }

    @Test
    fun encodesUppercase() {
        val encoded = NorviqJson.encodeToString(UppercaseUuidSerializer, UUID.fromString(upper.lowercase()))
        assertEquals("\"$upper\"", encoded)
    }

    @Test
    fun anythingElseFails() {
        val bad =
            listOf("null", "true", "1", "{}", "\"\"", "\"abc\"", "\"1-2-3-4-5\"", "\"${upper.replace("-", "")}\"")
        bad.forEach { assertThrows(it, SerializationException::class.java) { decode(it) } }
    }
}
