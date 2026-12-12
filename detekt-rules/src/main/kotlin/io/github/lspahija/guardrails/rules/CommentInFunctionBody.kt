package io.github.lspahija.guardrails.rules

import com.intellij.psi.PsiComment
import com.intellij.psi.util.PsiTreeUtil
import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.kdoc.psi.api.KDoc
import org.jetbrains.kotlin.psi.KtBlockExpression

/**
 * Flags line and block comments inside function bodies.
 *
 * Agents write comments to justify workarounds ("quick fix until..."), and the next agent copies both.
 * Nothing enforces a comment, so it goes stale. KDoc on declarations is fine.
 */
class CommentInFunctionBody(config: Config = Config.empty) : Rule(
    config,
    "Comments inside function bodies go stale, cannot be enforced, and give agents a place to justify workarounds.",
) {
    override fun visitComment(comment: PsiComment) {
        super.visitComment(comment)
        if (comment is KDoc) return
        if (comment.text.contains(GuardrailDirective.MARKER)) return
        if (PsiTreeUtil.getParentOfType(comment, KtBlockExpression::class.java, true) == null) return
        report(Finding(Entity.from(comment), MESSAGE))
    }

    private companion object {
        const val MESSAGE = "Comment inside a function body. Nothing enforces comments and agents copy them. " +
            "Fix: extract a well-named function or variable, or turn the rule into a lint/test. " +
            "If a comment is truly required, write `${GuardrailDirective.FORMAT}`."
    }
}
