package com.carbookr.ordermanagement.order.pricing

import com.carbookr.ordermanagement.customer.CustomerStatus
import java.math.BigDecimal

/** Discounts apply to products only, never to the shipping fee (A2). Amounts are positive, to be subtracted. */
object Discounts {

    private val STANDARD_RATE = BigDecimal("0.00")
    private val PREMIUM_RATE = BigDecimal("0.05")
    private val VIP_RATE = BigDecimal("0.10")
    private val VOLUME_DISCOUNT_THRESHOLD = BigDecimal("100.00")
    private val VOLUME_DISCOUNT_RATE = BigDecimal("0.05")

    fun customerDiscount(subtotal: BigDecimal, status: CustomerStatus): BigDecimal {
        val rate = when (status) {
            CustomerStatus.STANDARD -> STANDARD_RATE
            CustomerStatus.PREMIUM -> PREMIUM_RATE
            CustomerStatus.VIP -> VIP_RATE
        }
        return (subtotal * rate).roundToCents()
    }

    /** The threshold is evaluated on the rounded amount after customer discount, strictly above 100 (A2, A7). */
    fun volumeDiscount(amountAfterCustomerDiscount: BigDecimal): BigDecimal =
        if (amountAfterCustomerDiscount > VOLUME_DISCOUNT_THRESHOLD) {
            (amountAfterCustomerDiscount * VOLUME_DISCOUNT_RATE).roundToCents()
        } else {
            ZERO_AMOUNT
        }
}
