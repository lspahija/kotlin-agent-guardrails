package com.example.shop.rules

import io.gitlab.arturbosch.detekt.api.CodeSmell
import io.gitlab.arturbosch.detekt.api.Config
import io.gitlab.arturbosch.detekt.api.Debt
import io.gitlab.arturbosch.detekt.api.Entity
import io.gitlab.arturbosch.detekt.api.Issue
import io.gitlab.arturbosch.detekt.api.Rule
import io.gitlab.arturbosch.detekt.api.Severity
import org.jetbrains.kotlin.psi.KtNamedDeclaration
import org.jetbrains.kotlin.psi.KtParameter
import org.jetbrains.kotlin.psi.KtProperty

/**
 * A repo-specific rule: in this shop, money is always `java.math.BigDecimal`, never `Double` or `Float`.
 */
class MoneyAsDouble(config: Config = Config.empty) : Rule(config) {
    override val issue = Issue(
        javaClass.simpleName,
        Severity.Defect,
        "Money stored as a binary floating-point number loses cents to rounding.",
        Debt.TEN_MINS,
    )

    override fun visitParameter(parameter: KtParameter) {
        super.visitParameter(parameter)
        inspect(parameter, parameter.typeReference?.text)
    }

    override fun visitProperty(property: KtProperty) {
        super.visitProperty(property)
        inspect(property, property.typeReference?.text)
    }

    private fun inspect(declaration: KtNamedDeclaration, type: String?) {
        val name = declaration.name ?: return
        if (type?.removeSuffix("?") !in FLOATING_TYPES) return
        if (MONEY_WORDS.none { name.contains(it, ignoreCase = true) }) return
        val message = "`$name: $type` looks like money. In this repo money is java.math.BigDecimal. " +
            "Fix: declare it as BigDecimal and build values from strings, e.g. BigDecimal(\"19.99\")."
        report(CodeSmell(issue, Entity.atName(declaration), message))
    }

    private companion object {
        val FLOATING_TYPES = setOf("Double", "Float")
        val MONEY_WORDS = listOf("price", "amount", "total", "cost", "balance", "fee")
    }
}
