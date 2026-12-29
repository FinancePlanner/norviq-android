package org.norviq.core.network

import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

/**
 * Runs each test NORVIQ_TEST_REPEATS times, once by default, to give a race the chance to show. Around 100
 * is as far as one run goes: beyond that macOS runs out of local ports for a while ("Can't assign requested
 * address").
 */
internal class RepeatRule : TestRule {
    private val times = System.getenv("NORVIQ_TEST_REPEATS")?.toInt() ?: 1

    override fun apply(base: Statement, description: Description): Statement = object : Statement() {
        override fun evaluate() = repeat(times) { base.evaluate() }
    }
}
