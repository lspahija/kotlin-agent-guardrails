package io.github.lspahija.guardrails.rules

import io.gitlab.arturbosch.detekt.api.Config
import io.gitlab.arturbosch.detekt.api.RuleSet
import io.gitlab.arturbosch.detekt.api.RuleSetProvider

class GuardrailsRuleSetProvider : RuleSetProvider {
    override val ruleSetId: String = RULE_SET_ID

    override fun instance(config: Config): RuleSet = RuleSet(
        ruleSetId,
        listOf(
            CommentInFunctionBody(config),
            WallClockAccess(config),
            ThreadSleep(config),
            ConsoleOutput(config),
            SuppressionWithoutReason(config),
            VagueClassName(config),
        ),
    )

    companion object {
        const val RULE_SET_ID = "guardrails"
    }
}
