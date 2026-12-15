package com.carbookr.ordermanagement.order.pricing

import java.math.BigDecimal

/** Pricing input for one order line. Fails fast on invalid values (A7c: price and weight strictly positive). */
data class PricingLine(
    val quantity: Int,
    val unitPrice: BigDecimal,
    val unitWeightKg: BigDecimal,
) {
    init {
        require(quantity >= 1) { "quantity must be >= 1, was $quantity" }
        require(unitPrice > BigDecimal.ZERO) { "unitPrice must be > 0, was $unitPrice" }
        require(unitWeightKg > BigDecimal.ZERO) { "unitWeightKg must be > 0, was $unitWeightKg" }
    }

    val amount: BigDecimal get() = unitPrice * quantity.toBigDecimal()

    val weightKg: BigDecimal get() = unitWeightKg * quantity.toBigDecimal()
}
