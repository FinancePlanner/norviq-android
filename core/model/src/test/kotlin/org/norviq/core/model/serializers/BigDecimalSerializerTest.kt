package org.norviq.core.model.serializers

import java.math.BigDecimal
import kotlinx.serialization.SerializationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.norviq.core.model.NorviqJson

class BigDecimalSerializerTest {
    private fun decode(json: String): BigDecimal = NorviqJson.decodeFromString(BigDecimalSerializer, json)

    private fun encode(value: String): String = NorviqJson.encodeToString(BigDecimalSerializer, BigDecimal(value))

    @Test
    fun numbersAndStringsKeepTheirScale() {
        assertEquals(BigDecimal("1234.5600"), decode("1234.5600"))
        assertEquals(BigDecimal("1234.5600"), decode("\"1234.5600\""))
        assertEquals(BigDecimal("0.1"), decode("0.1"))
    }

    @Test
    fun digitsBeyondDoublePrecisionSurvive() {
        assertEquals(BigDecimal("12345678901234567.89"), decode("12345678901234567.89"))
    }

    @Test
    fun exponentInputDecodes() {
        // Go writes small floats as 1e-7.
        assertEquals(BigDecimal("0.0000001"), decode("1e-7"))
        assertEquals(BigDecimal("0.0000001"), decode("1e-07"))
        assertEquals(0, BigDecimal("1000").compareTo(decode("1E+3")))
    }

    @Test
    fun encodesAPlainJsonNumber() {
        assertEquals("1234.5600", encode("1234.5600"))
        assertEquals("0.1", encode("0.1"))
        assertEquals("1000", encode("1E+3"))
        assertEquals("0.00000001", encode("0.00000001"))
        assertEquals("0.0000001", encode("1e-07"))
        assertEquals("-12.50", encode("-12.50"))
    }

    @Test
    fun encodesANumberIntoATreeToo() {
        val element = NorviqJson.encodeToJsonElement(BigDecimalSerializer, BigDecimal("1E+3"))
        assertEquals("1000", element.toString())
    }

    @Test
    fun anythingElseFails() {
        val bad =
            listOf("null", "true", "{}", "[]", "\"\"", "\"abc\"", "\"1,5\"", "\"NaN\"", "1e999999999", "1e-999999999")
        bad.forEach { assertThrows(it, SerializationException::class.java) { decode(it) } }
    }
}
