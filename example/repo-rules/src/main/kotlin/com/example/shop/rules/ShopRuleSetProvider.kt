package com.example.shop.rules

import dev.detekt.api.RuleSet
import dev.detekt.api.RuleSetId
import dev.detekt.api.RuleSetProvider

class ShopRuleSetProvider : RuleSetProvider {
    override val ruleSetId = RuleSetId("shop")

    override fun instance(): RuleSet = RuleSet(ruleSetId, listOf(::MoneyAsDouble))
}
