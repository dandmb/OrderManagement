package com.carbookr.ordermanagement.order.pricing

import com.carbookr.ordermanagement.customer.CustomerStatus
import com.carbookr.ordermanagement.order.enums.ShippingZone

/** Single entry point of the order amount calculation. Pure and deterministic. */
object OrderPricing {

    fun price(status: CustomerStatus, zone: ShippingZone, lines: List<PricingLine>): PriceBreakdown {
        val subtotal = lines.sumOf { it.amount }.roundToCents()
        val totalWeightKg = lines.sumOf { it.weightKg }

        val customerDiscount = Discounts.customerDiscount(subtotal, status)
        val volumeDiscount = Discounts.volumeDiscount(subtotal - customerDiscount)
        val shippingFee = ShippingFees.shippingFee(zone, subtotal, totalWeightKg)

        // Never negative: defensive floor, unreachable with the current rules (discounts of at most 10 % then 5 %).
        val total = maxOf(subtotal - customerDiscount - volumeDiscount + shippingFee, ZERO_AMOUNT)

        return PriceBreakdown(subtotal, customerDiscount, volumeDiscount, shippingFee, total)
    }
}
