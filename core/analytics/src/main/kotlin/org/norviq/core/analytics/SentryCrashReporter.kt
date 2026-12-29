package org.norviq.core.analytics

import io.sentry.IScopes
import io.sentry.Sentry
import io.sentry.android.core.SentryAndroidOptions
import io.sentry.protocol.User

/** Crash reports through Sentry, which [init] starts. Until then the SDK takes calls and does nothing. */
internal class SentryCrashReporter(
    private val settings: SentrySettings,
    private val log: (String) -> Unit,
    private val init: (Sentry.OptionsConfiguration<SentryAndroidOptions>) -> Unit,
    private val scopes: () -> IScopes = Sentry::getCurrentScopes
) : CrashReporter {
    override fun start() {
        guarded { init(settings) }
    }

    override fun setUser(userId: String?): Boolean = guarded {
        val user = userId?.asUserId()?.let { User().apply { id = it } }
        with(scopes()) {
            setUser(user)
            if (user == null) {
                // They tell what the user before did.
                clearBreadcrumbs()
                // Given no trace to continue it starts a new one. Every report carries the ID of the current one.
                continueTrace(null, null)
            }
        }
    }

    override fun record(throwable: Throwable) {
        guarded { scopes().captureException(throwable) }
    }

    override fun breadcrumb(message: String) {
        guarded { scopes().addBreadcrumb(message) }
    }

    private fun guarded(block: () -> Unit) = attempt("Sentry", log, block)
}
