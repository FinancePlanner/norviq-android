package org.norviq.detekt

import dev.detekt.api.RuleName
import dev.detekt.api.RuleSet
import dev.detekt.api.RuleSetId
import dev.detekt.api.RuleSetProvider

/** Norviq's own detekt rules, configured under `norviq:` in `config/detekt/detekt.yml`. */
class NorviqRuleSetProvider : RuleSetProvider {
    override val ruleSetId = RuleSetId("norviq")

    override fun instance(): RuleSet = RuleSet(
        ruleSetId,
        mapOf(
            RuleName("CodeDetektCannotRead") to ::CodeDetektCannotRead,
            RuleName("NoStringLiteralForOwnComposable") to ::NoStringLiteralForOwnComposable,
            RuleName("NoStringLiteralInComposable") to ::NoStringLiteralInComposable
        )
    )
}
