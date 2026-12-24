package org.norviq.core.common

import java.time.Instant

/** The current time, injected so that tests can fix it. */
fun interface NowProvider {
    fun now(): Instant
}

/** The device's clock. */
class SystemNowProvider : NowProvider {
    override fun now(): Instant = Instant.now()
}
