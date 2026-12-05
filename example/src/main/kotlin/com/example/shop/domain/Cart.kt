package com.example.shop.domain

import java.math.BigDecimal

data class LineItem(val sku: String, val unitPrice: BigDecimal, val quantity: Int) {
    init {
        require(quantity > 0) { "quantity must be positive, was $quantity" }
    }

    val total: BigDecimal get() = unitPrice.multiply(BigDecimal(quantity))
}

class Cart(private val items: List<LineItem> = emptyList()) {
    fun add(item: LineItem): Cart = Cart(items + item)

    fun total(): BigDecimal = items.fold(BigDecimal.ZERO) { sum, item -> sum + item.total }

    fun isEmpty(): Boolean = items.isEmpty()
}
