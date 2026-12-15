package com.carbookr.ordermanagement.order.pricing

import com.carbookr.ordermanagement.customer.CustomerStatus

/** Single entry point of the order amount calculation (A2, A3, A4, A7, A7b). Pure and deterministic. */
object OrderPricing {

    fun price(status: CustomerStatus, zone: ShippingZone, lines: List<PricingLine>): PriceBreakdown {
        val subtotal = lines.sumOf { it.amount }.roundToCents()
        val totalWeightKg = lines.sumOf { it.weightKg }

        val customerDiscount = Discounts.customerDiscount(subtotal, status)
        val volumeDiscount = Discounts.volumeDiscount(subtotal - customerDiscount)
        val shippingFee = ShippingFees.shippingFee(zone, subtotal, totalWeightKg)

        // Invariant (A7b): the total is never negative. Unreachable with the current rules
        // (discounts are at most 10 % then 5 %, shipping fee >= 0), kept as a defensive floor.
        val total = maxOf(subtotal - customerDiscount - volumeDiscount + shippingFee, ZERO_AMOUNT)

        return PriceBreakdown(subtotal, customerDiscount, volumeDiscount, shippingFee, total)
    }
}
