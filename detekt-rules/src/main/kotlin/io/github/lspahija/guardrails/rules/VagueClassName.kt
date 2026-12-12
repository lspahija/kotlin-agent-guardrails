package io.github.lspahija.guardrails.rules

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.psi.KtClassOrObject

/**
 * Flags classes and objects named `*Util`, `*Utils`, `*Helper`, `*Helpers` or `*Manager`.
 *
 * These names describe a bucket, not a responsibility, so agents keep piling unrelated code into them.
 */
class VagueClassName(config: Config = Config.empty) : Rule(
    config,
    "Bucket names like *Util or *Helper attract unrelated code.",
) {
    override fun visitClassOrObject(classOrObject: KtClassOrObject) {
        super.visitClassOrObject(classOrObject)
        val name = classOrObject.name ?: return
        val suffix = VAGUE_SUFFIXES.firstOrNull { name.endsWith(it) && name.length > it.length } ?: return
        val message = "`$name` names a bucket (*$suffix), not a responsibility, so unrelated code piles into it. " +
            "Fix: name it after what it does (e.g. `InvoiceTotals`, `RetryPolicy`) or move each function " +
            "next to the type it operates on, as a member or extension."
        report(Finding(Entity.atName(classOrObject), message))
    }

    private companion object {
        val VAGUE_SUFFIXES = listOf("Utils", "Util", "Helpers", "Helper", "Manager")
    }
}
