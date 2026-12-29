package org.norviq.app

import java.io.IOException
import java.security.GeneralSecurityException
import java.util.Optional
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.norviq.app.start.DebugSignIn
import org.norviq.core.common.AppEnvironment.LOCAL
import org.norviq.core.common.AppEnvironment.PRODUCTION
import org.norviq.core.common.AppEnvironment.STAGING
import org.norviq.core.common.AppLanguage
import org.norviq.core.common.Appearance
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLog

private const val TITLE = 1

/** Robolectric is here for the log alone. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class DebugViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val settings = FakeSettings()
    private var signIns = 0
    private var signInFailure: Exception? = null

    @Before
    fun replaceMain() = Dispatchers.setMain(dispatcher)

    @After
    fun restoreMain() = Dispatchers.resetMain()

    private val signIn = object : DebugSignIn {
        override val title = TITLE

        override suspend fun signIn() {
            signIns++
            signInFailure?.let { throw it }
            delay(1_000)
        }
    }

    private fun viewModel(buildType: String, signIn: DebugSignIn? = this.signIn) =
        DebugViewModel(buildType, settings, Optional.ofNullable(signIn))

    /** Beta and release do not even have a [DebugSignIn]. This is what is left if one gets in by mistake. */
    @Test
    fun onlyADebugBuildSignsInWithoutAnAccount() = runTest(dispatcher) {
        assertEquals(TITLE, viewModel("debug").signInTitle)
        assertNull(viewModel("debug", signIn = null).signInTitle)
        listOf("beta", "release").forEach { buildType ->
            val viewModel = viewModel(buildType)
            assertNull(buildType, viewModel.signInTitle)
            viewModel.signIn()
        }
        runCurrent()
        assertEquals(0, signIns)
    }

    @Test
    fun twoTapsSignInOnce() = runTest(dispatcher) {
        val viewModel = viewModel("debug")

        viewModel.signIn()
        runCurrent()
        viewModel.signIn()
        runCurrent()

        assertEquals(1, signIns)
    }

    /** The Keystore or the disk can fail in many ways. */
    @Test
    fun aSignInThatCannotBeSavedDoesNotEndTheApp() = runTest(dispatcher) {
        signInFailure = GeneralSecurityException("the message stays out of the log")
        val viewModel = viewModel("debug")

        viewModel.signIn()
        runCurrent()

        assertTrue(ShadowLog.getLogs().any { it.msg == "Not signed in: java.security.GeneralSecurityException" })
        signInFailure = null
        viewModel.signIn()
        runCurrent()
        assertEquals("It can be tried again", 2, signIns)
    }

    /** What a build cannot use would end the session and then come out as production. */
    @Test
    fun theMenuOffersWhatTheBuildCanUse() {
        assertEquals(listOf(LOCAL, STAGING, PRODUCTION), viewModel("debug").environments)
        assertEquals(listOf(STAGING, PRODUCTION), viewModel("beta").environments)
    }

    @Test
    fun aReleaseHasNoMenu() {
        assertEquals(true, viewModel("debug").hasMenu)
        assertEquals(true, viewModel("beta").hasMenu)
        assertEquals(false, viewModel("release").hasMenu)
    }

    @Test
    fun choicesAreSaved() = runTest(dispatcher) {
        val viewModel = viewModel("debug")

        viewModel.setLanguage(AppLanguage.PORTUGUESE_PT)
        viewModel.setAppearance(Appearance.DARK)
        runCurrent()

        assertEquals(AppLanguage.PORTUGUESE_PT, settings.settings.value.language)
        assertEquals(Appearance.DARK, settings.settings.value.appearance)
    }

    @Test
    fun aChoiceThatCannotBeSavedDoesNotEndTheApp() = runTest(dispatcher) {
        settings.failure = IOException("disk full")
        val viewModel = viewModel("debug")

        viewModel.setLanguage(AppLanguage.PORTUGUESE_PT)
        viewModel.setAppearance(Appearance.DARK)
        runCurrent()

        assertEquals(AppLanguage.ENGLISH, settings.settings.value.language)
        assertEquals(Appearance.SYSTEM, settings.settings.value.appearance)
    }
}
