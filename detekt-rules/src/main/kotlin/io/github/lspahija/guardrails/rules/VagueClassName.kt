package io.github.lspahija.guardrails.rules

import io.gitlab.arturbosch.detekt.api.CodeSmell
import io.gitlab.arturbosch.detekt.api.Config
import io.gitlab.arturbosch.detekt.api.Debt
import io.gitlab.arturbosch.detekt.api.Entity
import io.gitlab.arturbosch.detekt.api.Issue
import io.gitlab.arturbosch.detekt.api.Rule
import io.gitlab.arturbosch.detekt.api.Severity
import org.jetbrains.kotlin.psi.KtClassOrObject

/**
 * Flags classes and objects named `*Util`, `*Utils`, `*Helper`, `*Helpers` or `*Manager`.
 *
 * These names describe a bucket, not a responsibility, so agents keep piling unrelated code into them.
 */
class VagueClassName(config: Config = Config.empty) : Rule(config) {
    override val issue = Issue(
        javaClass.simpleName,
        Severity.Maintainability,
        "Bucket names like *Util or *Helper attract unrelated code.",
        Debt.TWENTY_MINS,
    )

    override fun visitClassOrObject(classOrObject: KtClassOrObject) {
        super.visitClassOrObject(classOrObject)
        val name = classOrObject.name ?: return
        val suffix = VAGUE_SUFFIXES.firstOrNull { name.endsWith(it) && name.length > it.length } ?: return
        val message = "`$name` names a bucket (*$suffix), not a responsibility, so unrelated code piles into it. " +
            "Fix: name it after what it does (e.g. `InvoiceTotals`, `RetryPolicy`) or move each function " +
            "next to the type it operates on, as a member or extension."
        report(CodeSmell(issue, Entity.atName(classOrObject), message))
    }

    private companion object {
        val VAGUE_SUFFIXES = listOf("Utils", "Util", "Helpers", "Helper", "Manager")
    }
}
