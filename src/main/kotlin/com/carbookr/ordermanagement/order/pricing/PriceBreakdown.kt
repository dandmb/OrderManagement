package com.carbookr.ordermanagement.order.pricing

import java.math.BigDecimal

/** Detail of an order amount, every amount with 2 decimals; discounts are positive amounts to subtract (A7c). */
data class PriceBreakdown(
    val subtotal: BigDecimal,
    val customerDiscount: BigDecimal,
    val volumeDiscount: BigDecimal,
    val shippingFee: BigDecimal,
    val total: BigDecimal,
)
