package io.github.lspahija.guardrails.rules

import io.gitlab.arturbosch.detekt.api.CodeSmell
import io.gitlab.arturbosch.detekt.api.Config
import io.gitlab.arturbosch.detekt.api.Debt
import io.gitlab.arturbosch.detekt.api.Entity
import io.gitlab.arturbosch.detekt.api.Issue
import io.gitlab.arturbosch.detekt.api.Rule
import io.gitlab.arturbosch.detekt.api.Severity
import org.jetbrains.kotlin.com.intellij.psi.PsiComment
import org.jetbrains.kotlin.com.intellij.psi.util.PsiTreeUtil
import org.jetbrains.kotlin.kdoc.psi.api.KDoc
import org.jetbrains.kotlin.psi.KtBlockExpression

/**
 * Flags line and block comments inside function bodies.
 *
 * Agents write comments to justify workarounds ("quick fix until..."), and the next agent copies both.
 * Nothing enforces a comment, so it goes stale. KDoc on declarations is fine.
 */
class CommentInFunctionBody(config: Config = Config.empty) : Rule(config) {
    override val issue = Issue(
        javaClass.simpleName,
        Severity.Maintainability,
        "Comments inside function bodies go stale, cannot be enforced, and give agents a place to justify workarounds.",
        Debt.FIVE_MINS,
    )

    override fun visitComment(comment: PsiComment) {
        super.visitComment(comment)
        if (comment is KDoc) return
        if (comment.text.contains(GuardrailDirective.MARKER)) return
        if (PsiTreeUtil.getParentOfType(comment, KtBlockExpression::class.java, true) == null) return
        report(CodeSmell(issue, Entity.from(comment), MESSAGE))
    }

    private companion object {
        const val MESSAGE = "Comment inside a function body. Nothing enforces comments and agents copy them. " +
            "Fix: extract a well-named function or variable, or turn the rule into a lint/test. " +
            "If a comment is truly required, write `${GuardrailDirective.FORMAT}`."
    }
}
