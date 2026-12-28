package org.norviq.core.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class HeadersInterceptorTest {
    @get:Rule
    internal val fixture = ClientFixture()

    @Test
    fun everyCallSaysWhatTheClientCanDoAndTheLanguage() {
        fixture.run { fixture.service.item() }

        val headers = fixture.api.calls.single().headers
        assertEquals(listOf("ai-consent-v1"), headers.values("X-StockPlan-Client-Capabilities"))
        assertEquals("pt-PT", headers["Accept-Language"])
    }

    @Test
    fun mfaCapableCallAddsTheMfaCapability() {
        fixture.run { fixture.service.mfa() }

        val headers = fixture.api.calls.single().headers
        assertEquals(listOf("ai-consent-v1, mfa-auth-v1"), headers.values("X-StockPlan-Client-Capabilities"))
    }

    @Test
    fun userAgentNamesTheAndroidApp() {
        fixture.run { fixture.service.item() }

        val userAgent = checkNotNull(fixture.api.calls.single().headers["User-Agent"])
        assertTrue(userAgent, userAgent.startsWith("Norviq-Android/"))
        // The server takes CFNetwork for an old iOS build and skips the consent check.
        assertFalse(userAgent, "CFNetwork" in userAgent)
    }

    @Test
    fun anAppWithoutAVersionSaysSo() {
        assertEquals("Norviq-Android/0.1.0", userAgentOf("0.1.0"))
        assertEquals("Norviq-Android/unknown", userAgentOf(null))
    }

    @Test
    fun theRefreshCallCarriesThemToo() {
        fixture.api.expireAccessToken()
        fixture.run { fixture.service.item() }

        val headers = fixture.api.refreshes.single().headers
        assertEquals("ai-consent-v1", headers["X-StockPlan-Client-Capabilities"])
        assertEquals("Norviq-Android/1.0", headers["User-Agent"])
        assertEquals(null, headers["Authorization"])
    }
}
