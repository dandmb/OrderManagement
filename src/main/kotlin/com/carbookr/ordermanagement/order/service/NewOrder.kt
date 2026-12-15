package com.carbookr.ordermanagement.order.service

import com.carbookr.ordermanagement.order.pricing.ShippingZone

/** Validated creation request (C1): catalog prices and weights are not part of it (A8). */
data class NewOrder(
    val customerId: Long,
    val shippingZone: ShippingZone,
    val lines: List<NewOrderLine>,
)

data class NewOrderLine(
    val productId: Long,
    val quantity: Int,
)
