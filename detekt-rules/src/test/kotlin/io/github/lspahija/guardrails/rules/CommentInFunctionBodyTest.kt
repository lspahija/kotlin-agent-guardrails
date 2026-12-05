package io.github.lspahija.guardrails.rules

import io.gitlab.arturbosch.detekt.test.lint
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CommentInFunctionBodyTest {
    private val rule = CommentInFunctionBody()

    @Test
    fun `flags line and block comments inside a function body`() {
        val findings = rule.lint(
            """
            fun total(prices: List<Int>): Int {
                // quick fix until the pricing service is fixed
                val sum = prices.sum()
                /* clamp negative totals */
                return maxOf(sum, 0)
            }
            """.trimIndent(),
        )
        assertEquals(2, findings.size)
        assertTrue(findings.first().message.contains("extract a well-named function"))
    }

    @Test
    fun `flags comments inside lambdas and accessors`() {
        val findings = rule.lint(
            """
            class Cart(private val items: List<Int>) {
                val total: Int
                    get() {
                        // sum everything
                        return items.sum()
                    }

                fun forEach() = items.forEach {
                    // log it
                    it.toString()
                }
            }
            """.trimIndent(),
        )
        assertEquals(2, findings.size)
    }

    @Test
    fun `allows KDoc, declaration-level comments and guardrail directives`() {
        val findings = rule.lint(
            """
            // File-level notes are fine.
            /** Totals a cart. */
            class Cart {
                // Member-level comments are outside function bodies.
                fun total(prices: List<Int>): Int {
                    // guardrail: vendor API returns negatives during migration (expires 2099-01-01)
                    return maxOf(prices.sum(), 0)
                }
            }
            """.trimIndent(),
        )
        assertEquals(0, findings.size)
    }
}
