package org.norviq.core.model.serializers

import java.time.Instant
import kotlinx.serialization.SerializationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.norviq.core.model.NorviqJson

class LenientInstantSerializerTest {
    private fun decode(json: String): Instant = NorviqJson.decodeFromString(LenientInstantSerializer, json)

    private fun assertDecodes(expected: String, vararg inputs: String) {
        inputs.forEach { assertEquals(it, Instant.parse(expected), decode(it)) }
    }

    @Test
    fun isoStrings() {
        assertDecodes("2026-11-24T10:15:30Z", "\"2026-11-24T10:15:30Z\"", "\"2026-11-24T10:15:30.000Z\"")
        assertDecodes("2026-11-24T10:15:30.123Z", "\"2026-11-24T10:15:30.123Z\"")
        assertDecodes("2026-11-24T10:15:30.123456789Z", "\"2026-11-24T10:15:30.123456789Z\"")
    }

    @Test
    fun utcOffsets() {
        assertDecodes("2026-11-24T10:15:30Z", "\"2026-11-24T11:15:30+01:00\"", "\"2026-11-24T05:15:30-05:00\"")
    }

    @Test
    fun dateOnlyIsUtcMidnight() {
        assertDecodes("2026-11-24T00:00:00Z", "\"2026-11-24\"")
    }

    @Test
    fun secondsSince2001() {
        assertDecodes(
            "2026-11-24T10:15:30Z",
            "817208130",
            "817208130.0",
            "8.1720813E8",
            "\"817208130\"",
            "\"817208130.0\""
        )
        assertDecodes("2001-01-01T00:00:00Z", "0")
    }

    @Test
    fun fractionalSecondsKeepTheirMilliseconds() {
        assertDecodes("2026-11-24T10:15:30.123Z", "817208130.123", "\"817208130.123\"")
        assertDecodes("2000-12-31T23:59:59.750Z", "-0.25")
    }

    @Test
    fun anythingElseFails() {
        val bad =
            listOf(
                "null",
                "true",
                "{}",
                "[]",
                "\"\"",
                "\"abc\"",
                "\" 817208130\"",
                "\"NaN\"",
                "\"2026-11-24T10:15:30\"",
                "\"2026-11-24T10:15Z\"",
                "\"2026-11-24 10:15:30Z\"",
                "\"2026-02-30\"",
                "\"2026-02-30T10:15:30Z\"",
                "\"+12026-11-24\"",
                "1e30",
                "-1e30",
                "1e999999999",
                "1e-999999999"
            )
        bad.forEach { assertThrows(it, SerializationException::class.java) { decode(it) } }
    }

    @Test
    fun encodesSecondPrecisionUtcWithoutRounding() {
        val encoded = NorviqJson.encodeToString(LenientInstantSerializer, Instant.parse("2026-11-24T10:15:30.999Z"))
        assertEquals("\"2026-11-24T10:15:30Z\"", encoded)
    }
}
