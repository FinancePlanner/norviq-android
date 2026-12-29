package org.norviq.core.model

import java.math.BigDecimal
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.serializer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.norviq.core.model.serializers.BigDecimalSerializer

class ApiEnvelopeTest {
    @Serializable
    private data class Item(val id: Int)

    @Serializable
    private data class Defaults(val id: Int = 0, val name: String = "")

    @Serializable
    private data class OwnData(val data: Item? = null, val total: Int = 0)

    @Serializable
    private data class Money(@Serializable(with = BigDecimalSerializer::class) val amount: BigDecimal)

    private fun <T> decode(serializer: kotlinx.serialization.KSerializer<T>, body: String): T =
        NorviqJson.decodeBareOrEnvelope(serializer, body)

    @Test
    fun bareAndEnvelopeGiveTheSameValue() {
        assertEquals(Item(1), decode(serializer<Item>(), """{"id":1}"""))
        assertEquals(Item(1), decode(serializer<Item>(), """{"data":{"id":1},"message":"ok"}"""))
    }

    @Test
    fun allDefaultsTypeKeepsItsValuesInsideAnEnvelope() {
        assertEquals(
            Defaults(7, "a"),
            decode(serializer<Defaults>(), """{"data":{"id":7,"name":"a"},"message":"ok"}""")
        )
    }

    @Test
    fun typeWithItsOwnDataFieldDecodesBare() {
        assertEquals(OwnData(Item(2), 5), decode(serializer<OwnData>(), """{"data":{"id":2},"total":5}"""))
    }

    @Test
    fun listsDecodeBareAndInsideAnEnvelope() {
        val serializer = ListSerializer(serializer<Item>())
        assertEquals(listOf(Item(1), Item(2)), decode(serializer, """[{"id":1},{"id":2}]"""))
        assertEquals(listOf(Item(3)), decode(serializer, """{"data":[{"id":3}]}"""))
    }

    @Test
    fun mapsDecodeBare() {
        val serializer = MapSerializer(String.serializer(), Int.serializer())
        assertEquals(mapOf("a" to 1), decode(serializer, """{"a":1}"""))
    }

    @Test
    fun emptyBodyDecodesBare() {
        // The server leaves empty optionals out, so this is a whole response.
        assertEquals(Defaults(), decode(serializer<Defaults>(), "{}"))
    }

    @Test
    fun bodyWithOnlyUnknownFieldsDecodesBare() {
        assertEquals(Defaults(), decode(serializer<Defaults>(), """{"newField":1}"""))
        assertEquals(Defaults(), decode(serializer<Defaults>(), """{"message":"ok"}"""))
    }

    @Test
    fun emptyBodyStillNeedsTheRequiredFields() {
        assertThrows(SerializationException::class.java) { decode(serializer<Item>(), "{}") }
    }

    @Test
    fun nullDataFails() {
        val body = """{"data":null,"message":"x"}"""
        assertThrows(SerializationException::class.java) { decode(serializer<Defaults>(), body) }
        assertThrows(SerializationException::class.java) { decode(ListSerializer(serializer<Item>()), body) }
        // The targets above would refuse a null anyway; this one would take it.
        assertThrows(SerializationException::class.java) { decode(serializer<Defaults>().nullable, body) }
    }

    @Test
    fun bodyThatFitsNeitherShapeFails() {
        listOf("""{"other":1}""", """{"data":{"other":1}}""", "[1]", "<html>", "").forEach { body ->
            assertThrows(body, SerializationException::class.java) { decode(serializer<Item>(), body) }
        }
    }

    @Test
    fun objectOrArrayWhereAPrimitiveBelongsFails() {
        listOf("{}", "[]", "[1]", """{"data":{}}""", """{"data":[]}""").forEach { body ->
            assertThrows(body, SerializationException::class.java) { decode(Int.serializer(), body) }
            assertThrows(body, SerializationException::class.java) { decode(String.serializer(), body) }
        }
        assertEquals(1, decode(Int.serializer(), """{"data":1}"""))
    }

    @Test
    fun moneyKeepsItsScaleInsideAnEnvelope() {
        assertEquals(
            Money(BigDecimal("1234.5600")),
            decode(serializer<Money>(), """{"data":{"amount":1234.5600}}""")
        )
    }

    @Test
    fun envelopeRoundTrips() {
        val serializer = serializer<ApiEnvelope<Item>>()
        val envelope = ApiEnvelope(Item(1), "ok")
        val json = """{"data":{"id":1},"message":"ok"}"""
        assertEquals(json, NorviqJson.encodeToString(serializer, envelope))
        assertEquals(envelope, decode(serializer, json))
        assertEquals(ApiEnvelope<Item>(), decode(serializer, "{}"))
    }
}
