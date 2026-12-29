package org.norviq.core.common

import org.junit.Assert.assertEquals
import org.junit.Test

class AppEnvironmentTest {
    @Test
    fun releaseIsLockedToProduction() {
        listOf(null, "LOCAL", "STAGING", "PRODUCTION").forEach { saved ->
            assertEquals(saved, AppEnvironment.PRODUCTION, AppEnvironment.resolve("release", saved))
        }
    }

    @Test
    fun debugDefaultsToLocal() {
        assertEquals(AppEnvironment.LOCAL, AppEnvironment.resolve("debug", null))
    }

    @Test
    fun betaDefaultsToProduction() {
        assertEquals(AppEnvironment.PRODUCTION, AppEnvironment.resolve("beta", null))
    }

    @Test
    fun debugHonoursEverySavedEnvironment() {
        AppEnvironment.entries.forEach { saved ->
            assertEquals(saved, AppEnvironment.resolve("debug", saved.name))
        }
    }

    @Test
    fun betaHonoursStagingAndProduction() {
        listOf(AppEnvironment.STAGING, AppEnvironment.PRODUCTION).forEach { saved ->
            assertEquals(saved, AppEnvironment.resolve("beta", saved.name))
        }
    }

    @Test
    fun betaNeverUsesLocal() {
        assertEquals(AppEnvironment.PRODUCTION, AppEnvironment.resolve("beta", "LOCAL"))
    }

    @Test
    fun unrecognisedSavedValueFallsBackToTheDefault() {
        assertEquals(AppEnvironment.LOCAL, AppEnvironment.resolve("debug", "garbage"))
        assertEquals(AppEnvironment.LOCAL, AppEnvironment.resolve("debug", "staging"))
        assertEquals(AppEnvironment.PRODUCTION, AppEnvironment.resolve("beta", "staging"))
    }

    @Test
    fun unknownBuildTypeIsAlwaysProduction() {
        listOf("qa", "Debug", "Release", "").forEach { buildType ->
            listOf(null, "LOCAL", "STAGING", "garbage").forEach { saved ->
                val resolved = AppEnvironment.resolve(buildType, saved)
                assertEquals("$buildType/$saved", AppEnvironment.PRODUCTION, resolved)
            }
        }
    }

    @Test
    fun eachEnvironmentPointsAtItsApi() {
        assertEquals("http://10.0.2.2:8080", AppEnvironment.LOCAL.apiBaseUrl)
        assertEquals("https://norviq-api-staging.tail562587.ts.net", AppEnvironment.STAGING.apiBaseUrl)
        assertEquals("https://api.norviq.org", AppEnvironment.PRODUCTION.apiBaseUrl)
    }
}
