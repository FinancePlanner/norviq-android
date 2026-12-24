package org.norviq.core.network

import java.util.concurrent.TimeUnit
import okhttp3.Call
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.norviq.core.model.ApiError
import org.norviq.core.model.ApiException

class DerivedCallFactoriesTest {
    @get:Rule
    internal val fixture = ClientFixture()
    private val api get() = fixture.api
    private lateinit var calls: Call.Factory

    @Before
    fun derive() {
        calls = fixture.derivedCalls.create { callTimeout(5, TimeUnit.MINUTES) }
        api.onCall = { item() }
    }

    private fun stream(): Call = calls.newCall(
        Request.Builder().url(fixture.retrofit.baseUrl().newBuilder().encodedPath("/v1/item").build()).build()
    )

    @Test
    fun derivedCallHasItsOwnTimeoutsAndCarriesTheToken() {
        val call = stream()
        assertEquals(TimeUnit.MINUTES.toNanos(5), call.timeout().timeoutNanos())

        call.execute().close()

        assertEquals(listOf("Bearer A1"), api.authorizations)
    }

    @Test
    fun derivedCallIsRefusedAfterASignOut() {
        val call = stream()
        fixture.run { fixture.store.clear() }

        val failure = assertThrows(ApiException::class.java) { call.execute() }

        assertTrue("${failure.error}", failure.error is ApiError.Unauthorized)
        assertEquals(0, api.calls.size)
    }

    @Test
    fun derivedFactoryWorksForARetrofitService() {
        val service = fixture.retrofit.newBuilder().callFactory(calls).build().create(TestApi::class.java)

        assertEquals(Item(1), fixture.run { service.item() })
        assertEquals(Item(1), fixture.run { service.open() })

        assertEquals(listOf("Bearer A1", null), api.authorizations)
    }
}
