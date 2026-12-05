package com.example.shop.domain

import java.math.BigDecimal
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class CheckoutTest {
    private val now = Instant.parse("2026-01-01T00:00:00Z")
    private val checkout = Checkout(Clock.fixed(now, ZoneOffset.UTC))

    @Test
    fun `receipt totals the cart and is stamped by the injected clock`() {
        val cart = Cart()
            .add(LineItem("apple", BigDecimal("0.50"), 4))
            .add(LineItem("pear", BigDecimal("1.25"), 2))

        val receipt = checkout.checkout(cart)

        assertEquals(BigDecimal("4.50"), receipt.total)
        assertEquals(now, receipt.issuedAt)
    }

    @Test
    fun `an empty cart cannot be checked out`() {
        assertFailsWith<IllegalArgumentException> { checkout.checkout(Cart()) }
    }

    @Test
    fun `line items need a positive quantity`() {
        assertFailsWith<IllegalArgumentException> { LineItem("apple", BigDecimal.ONE, 0) }
    }
}
