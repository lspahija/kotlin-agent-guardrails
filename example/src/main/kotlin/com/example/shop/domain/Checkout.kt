package com.example.shop.domain

import java.math.BigDecimal
import java.time.Clock
import java.time.Instant

data class Receipt(val total: BigDecimal, val issuedAt: Instant)

class Checkout(private val clock: Clock) {
    fun checkout(cart: Cart): Receipt {
        require(!cart.isEmpty()) { "cannot check out an empty cart" }
        return Receipt(cart.total(), Instant.now(clock))
    }
}
