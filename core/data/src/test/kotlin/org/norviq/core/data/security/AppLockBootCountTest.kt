package org.norviq.core.data.security

import javax.inject.Singleton
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.norviq.core.data.di.SecurityModule
import org.norviq.core.datastore.TimeOfLeaving

/** When the phone is asked how often it was started, which takes a call to another process. */
@OptIn(ExperimentalCoroutinesApi::class)
class AppLockBootCountTest {
    private val phone = FakePhone()

    private fun test(body: suspend FakePhone.() -> Unit) = phone.test.runTest { phone.body() }

    /** Nothing of this launch waits, so what was asked by its end was asked on its thread. */
    @Test
    fun aProcessWithoutASessionAsksAtItsLaunchAndNotOnItsThread() = test {
        start().lockAtLaunch(hasRestoredSession = false, isEnabled = true)
        assertEquals(0, bootCountQuestions)

        test.runCurrent()

        assertEquals(1, bootCountQuestions)
    }

    /** No time of leaving is saved, so the decision about the lock does not need the count. */
    @Test
    fun aProcessWithASessionAsksAtItsLaunchToo() = test {
        start().lockAtLaunch(hasRestoredSession = true, isEnabled = true)
        test.runCurrent()

        assertEquals(1, bootCountQuestions)
    }

    @Test
    fun anAppThatIsLeftBeforeTheAnswerSavesTheTimeAllTheSame() = test {
        val app = startOpen()

        app.appDidEnterBackground()

        assertEquals(TimeOfLeaving(7, sinceBoot), preferences.leftAt)
    }

    /** The clock keeps the count. So the one that is asked at the launch must be the one that answers later. */
    @Test
    fun theAppHasOneClock() {
        val provider = SecurityModule.Companion::class.java.declaredMethods.single { it.name == "bootClock" }

        assertTrue(provider.isAnnotationPresent(Singleton::class.java))
    }

    @Test
    fun aQuestionThatFailsIsOnlyLogged() = test {
        beforeBootCount = { throw SecurityException("not for this app") }

        startOpen()
        test.runCurrent()

        assertEquals(listOf("Boot count not asked for: java.lang.SecurityException"), log)
    }
}
