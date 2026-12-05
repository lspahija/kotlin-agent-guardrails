package com.example.shop.rules

import io.gitlab.arturbosch.detekt.api.Config
import io.gitlab.arturbosch.detekt.api.RuleSet
import io.gitlab.arturbosch.detekt.api.RuleSetProvider

class ShopRuleSetProvider : RuleSetProvider {
    override val ruleSetId: String = "shop"

    override fun instance(config: Config): RuleSet = RuleSet(ruleSetId, listOf(MoneyAsDouble(config)))
}
