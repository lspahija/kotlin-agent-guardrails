package com.example.shop.domain

import java.math.BigDecimal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CartTest {
    @Test
    fun `a new cart is empty and totals zero`() {
        val cart = Cart()

        assertTrue(cart.isEmpty())
        assertEquals(BigDecimal.ZERO, cart.total())
    }

    @Test
    fun `adding returns a new cart and leaves the original unchanged`() {
        val original = Cart()

        val updated = original.add(LineItem("apple", BigDecimal("0.50"), 2))

        assertTrue(original.isEmpty())
        assertFalse(updated.isEmpty())
        assertEquals(BigDecimal("1.00"), updated.total())
    }
}
