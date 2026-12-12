package io.github.lspahija.guardrails.rules

import dev.detekt.api.RuleSet
import dev.detekt.api.RuleSetId
import dev.detekt.api.RuleSetProvider

class GuardrailsRuleSetProvider : RuleSetProvider {
    override val ruleSetId = RuleSetId(RULE_SET_ID)

    override fun instance(): RuleSet = RuleSet(
        ruleSetId,
        listOf(
            ::CommentInFunctionBody,
            ::WallClockAccess,
            ::ThreadSleep,
            ::ConsoleOutput,
            ::SuppressionWithoutReason,
            ::VagueClassName,
        ),
    )

    companion object {
        const val RULE_SET_ID = "guardrails"
    }
}
