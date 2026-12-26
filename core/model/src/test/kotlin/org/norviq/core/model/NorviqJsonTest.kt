package org.norviq.core.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.serializer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class NorviqJsonTest {
    @Serializable
    private data class Request(val a: Int = 0, val b: String? = null)

    private enum class Kind { BUY, UNKNOWN }

    @Serializable
    private data class Response(val kind: Kind = Kind.UNKNOWN)

    @Test
    fun defaultsAreSentAndNullsAreLeftOut() {
        assertEquals("""{"a":0}""", NorviqJson.encodeToString(serializer<Request>(), Request()))
    }

    @Test
    fun unknownKeysAreIgnoredAndUnknownValuesTakeTheDefault() {
        assertEquals(Response(), NorviqJson.decodeFromString(serializer<Response>(), """{"kind":"SWAP","new":1}"""))
    }

    @Test
    fun inputIsNotLenient() {
        assertThrows(SerializationException::class.java) {
            NorviqJson.decodeFromString(serializer<Request>(), """{a:1}""")
        }
    }
}
