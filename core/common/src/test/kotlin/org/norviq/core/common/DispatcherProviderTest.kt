package org.norviq.core.common

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Test

class DispatcherProviderTest {
    private val dispatchers: DispatcherProvider = DefaultDispatcherProvider()

    @Test
    fun providesTheStandardDispatchers() {
        assertProvides(dispatchers)
    }

    @Test
    fun ioAndDefaultRunWorkOffTheCallingThread() = runBlocking {
        val caller = Thread.currentThread()
        assertNotEquals(caller, withContext(dispatchers.io) { Thread.currentThread() })
        assertNotEquals(caller, withContext(dispatchers.default) { Thread.currentThread() })
    }

    // The expected dispatchers are parameters because InjectDispatcher forbids naming them elsewhere.
    // Only identity for main: a plain JVM has no main thread to dispatch to.
    private fun assertProvides(
        provider: DispatcherProvider,
        main: CoroutineDispatcher = Dispatchers.Main,
        io: CoroutineDispatcher = Dispatchers.IO,
        default: CoroutineDispatcher = Dispatchers.Default
    ) {
        assertSame(main, provider.main)
        assertSame(io, provider.io)
        assertSame(default, provider.default)
    }
}
