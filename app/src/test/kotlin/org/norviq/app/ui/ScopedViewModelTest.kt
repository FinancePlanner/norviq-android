package org.norviq.app.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.norviq.app.MainUiState
import org.norviq.app.Phase
import org.norviq.core.common.AppEnvironment
import org.norviq.core.common.AppLanguage
import org.norviq.core.common.Appearance
import org.norviq.core.common.NowProvider
import org.norviq.core.designsystem.theme.NorviqTheme
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

private const val NAME = "name"

@AndroidEntryPoint
internal class EmptyActivity : ComponentActivity()

@HiltViewModel
internal class FormViewModel @Inject constructor(val now: NowProvider, val saved: SavedStateHandle) : ViewModel() {
    var isCleared = false

    override fun onCleared() {
        isCleared = true
    }
}

/** What a screen gets from `hiltViewModel()`: one of the visit when signed out, one of the session when signed in. */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class)
class ScopedViewModelTest {
    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose = createEmptyComposeRule()

    private val visits =
        listOf("v1", "v2").map {
            MainUiState(Phase.SIGNED_OUT, Appearance.SYSTEM, AppLanguage.ENGLISH, AppEnvironment.LOCAL, visit = it)
        }
    private val sessions = listOf("s1", "s2").map { visits.first().copy(phase = Phase.SIGNED_IN, sessionId = it) }
    private var state by mutableStateOf(visits.first())
    private lateinit var shown: FormViewModel

    private fun open(saved: ByteArray? = null): ActivityController<EmptyActivity> {
        val activity = Robolectric.buildActivity(EmptyActivity::class.java)
        if (saved == null) activity.setup() else activity.setup(saved.toBundle())
        activity.get().showTheApp()
        compose.waitForIdle()
        return activity
    }

    private fun ComponentActivity.showTheApp() = setContent {
        NorviqTheme {
            NorviqApp(
                state = state,
                onReadAgain = {},
                onSignOut = {},
                onClearAppData = {},
                signedOut = {
                    val form = hiltViewModel<FormViewModel>()
                    SideEffect { shown = form }
                },
                signedIn = {
                    val form = hiltViewModel<FormViewModel>()
                    SideEffect { shown = form }
                }
            )
        }
    }

    private fun show(next: MainUiState) {
        compose.runOnUiThread { state = next }
        compose.waitForIdle()
    }

    private fun ActivityController<*>.end() = pause().stop().destroy()

    @Test
    fun aViewModelOfHiltServesOneVisitOrOneSession() = listOf(visits, sessions).forEach { (one, other) ->
        state = one
        val activity = open()
        val first = shown
        assertFalse(first.isCleared)

        show(one.copy(appearance = Appearance.DARK))
        assertSame("As long as it lasts", first, shown)

        show(other)
        assertNotSame("$other", first, shown)
        assertTrue("$one", first.isCleared)
        assertFalse("$other", shown.isCleared)
        activity.end()
    }

    @Test
    fun whatItSavesIsForTheSameVisitOrSessionOnly() = listOf(visits, sessions).forEach { (one, other) ->
        state = one
        val activity = open()
        val first = shown
        first.saved[NAME] = "Alice"
        val saved = Bundle().also { activity.saveInstanceState(it) }.toBytes()
        activity.end()

        listOf(one to "Alice", other to null).forEach { (next, expected) ->
            state = next
            val again = open(saved)
            assertNotSame(first, shown)
            if (expected == null) assertNull("$next", shown.saved[NAME]) else assertEquals(expected, shown.saved[NAME])
            again.end()
        }
    }
}
