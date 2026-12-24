package org.norviq.detekt

import dev.detekt.api.RuleSetProvider
import dev.detekt.core.config.YamlConfig
import java.io.File
import java.util.ServiceLoader
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * detekt does not check the rule names under a plugin's section of `detekt.yml`: a misspelt one
 * silently leaves its rule off.
 */
class NorviqRuleSetProviderTest {
    @Test
    fun `detekt yml turns on every rule of the set, by its exact name`() {
        val provider = ServiceLoader.load(RuleSetProvider::class.java).single { it is NorviqRuleSetProvider }
        val section =
            File(System.getProperty("norviq.detekt.config")).reader().use {
                YamlConfig.load(it).subConfig(provider.ruleSetId.value)
            }
        val active = section.subConfigKeys().filter { section.subConfig(it).valueOrDefault("active", false) }
        assertEquals(provider.instance().rules.keys.map { it.value }.toSet(), active.toSet())
    }
}
