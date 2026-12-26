package org.norviq.core.analytics

/** Crash reports. Texts are cleaned before they are sent, but the rules of [Analytics] hold for a breadcrumb too. */
interface CrashReporter {
    /** Starts reporting. The first thing `Application.onCreate` does, so that a crash during launch is reported. */
    fun start()

    /**
     * The UUID of the signed-in user, or null for nobody. Anything else counts as nobody. [Analytics] calls it when
     * somebody signs in or out.
     *
     * False if it did not work, and the reports still go out under the user before.
     */
    fun setUser(userId: String?): Boolean

    /**
     * Reports an error the app recovered from. One whose message can quote a server or a person should be
     * [SafeToReport][org.norviq.core.common.SafeToReport].
     */
    fun record(throwable: Throwable)

    /** Leaves a note that goes along with the next report. */
    fun breadcrumb(message: String)
}

/** For a build that reports nothing. */
internal object NoOpCrashReporter : CrashReporter {
    override fun start() = Unit

    override fun setUser(userId: String?) = true

    override fun record(throwable: Throwable) = Unit

    override fun breadcrumb(message: String) = Unit
}
