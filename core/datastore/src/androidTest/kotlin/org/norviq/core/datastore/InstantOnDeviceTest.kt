package org.norviq.core.datastore

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test
import org.norviq.core.model.NorviqJson
import org.norviq.core.model.serializers.LenientInstantSerializer

/**
 * The dates of the API, read by the `java.time` of the phone: that of an old Android does less than the one the other
 * tests run on. It belongs to `core/model`, which is no Android module. This one has a device test already.
 */
class InstantOnDeviceTest {
    @Test
    fun anOffsetIsRead() = assertEquals(
        Instant.ofEpochSecond(1_767_258_000),
        NorviqJson.decodeFromString(LenientInstantSerializer, "\"2026-01-01T10:00:00+01:00\"")
    )
}
