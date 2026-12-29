package org.norviq.core.analytics

/** For a build that measures nothing. */
internal object NoOpAnalytics : Analytics {
    override fun start() = Unit

    override fun track(event: String, properties: Map<String, Any?>) = Unit

    override fun identify(userId: String) = Unit

    override fun reset(onForgotten: () -> Unit) = onForgotten()
}
