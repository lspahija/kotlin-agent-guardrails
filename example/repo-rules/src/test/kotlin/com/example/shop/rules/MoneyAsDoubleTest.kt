package com.example.shop.rules

import io.gitlab.arturbosch.detekt.test.lint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MoneyAsDoubleTest {
    private val rule = MoneyAsDouble()

    @Test
    fun `flags money held in floating-point types`() {
        val findings = rule.lint(
            """
            data class Coupon(val amount: Double, val minimumTotal: Float?)
            val shippingFee: Double = 4.99
            """.trimIndent(),
        )
        assertEquals(3, findings.size)
        assertTrue(findings.first().message.contains("declare it as BigDecimal"))
    }

    @Test
    fun `allows BigDecimal money and non-money doubles`() {
        val findings = rule.lint(
            """
            import java.math.BigDecimal
            data class Coupon(val amount: BigDecimal, val weightKg: Double)
            """.trimIndent(),
        )
        assertEquals(0, findings.size)
    }
}
