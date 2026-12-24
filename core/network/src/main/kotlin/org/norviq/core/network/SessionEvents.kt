package org.norviq.core.network

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** What happens to the session without the user asking for it. */
interface SessionEvents {
    /** One emission per forced sign-out. The tokens are already gone when it arrives. */
    val invalidated: SharedFlow<Unit>
}

@Singleton
internal class SessionEventBus @Inject constructor() : SessionEvents {
    // Emitting never waits for a collector: it happens on a thread that a network call is blocking.
    private val emissions =
        MutableSharedFlow<Unit>(extraBufferCapacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    override val invalidated: SharedFlow<Unit> = emissions.asSharedFlow()

    fun emitInvalidated() {
        emissions.tryEmit(Unit)
    }
}
