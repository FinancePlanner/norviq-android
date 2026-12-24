package org.norviq.core.network

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.norviq.core.common.AppEnvironment

class ApiOriginsTest {
    @get:Rule
    internal val fixture = ClientFixture()

    @Test
    fun eachCallGoesToTheEnvironmentThatIsCurrent() {
        fixture.run { fixture.service.item() }
        fixture.environment = AppEnvironment.PRODUCTION
        fixture.other.onCall = { item(2) }

        assertEquals(Item(2), fixture.run { fixture.service.item() })
        assertEquals(1, fixture.api.calls.size)
        assertEquals("/v1/item", fixture.other.calls.single().target)
    }

    @Test
    fun appUsesTheAddressOfEachEnvironment() {
        val origins = NetworkModule.apiOrigins()

        AppEnvironment.entries.forEach { environment ->
            assertEquals("${environment.apiBaseUrl}/", origins.of(environment).toString())
        }
    }
}
