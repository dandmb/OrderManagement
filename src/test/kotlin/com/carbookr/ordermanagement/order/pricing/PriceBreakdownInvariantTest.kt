package com.carbookr.ordermanagement.order.pricing

import com.carbookr.ordermanagement.customer.CustomerStatus
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.Arguments.arguments
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigDecimal

/**
 * CA30: bounds that hold for every breakdown, stated independently of the implementation
 * (no copy of the total formula), over status x zone x line.
 */
class PriceBreakdownInvariantTest {

    @ParameterizedTest(name = "{0} {1}, {2}")
    @MethodSource("combinations")
    fun `every breakdown stays within the bounds of the rules`(status: CustomerStatus, zone: ShippingZone, line: PricingLine) {
        val breakdown = OrderPricing.price(status, zone, listOf(line))
        val amounts = mapOf(
            "subtotal" to breakdown.subtotal,
            "customerDiscount" to breakdown.customerDiscount,
            "volumeDiscount" to breakdown.volumeDiscount,
            "shippingFee" to breakdown.shippingFee,
            "total" to breakdown.total,
        )

        amounts.forEach { (name, amount) ->
            assertThat(amount.scale()).`as`("$name ($amount) has 2 decimals in $breakdown").isEqualTo(2)
            assertThat(amount).`as`("$name ($amount) is not negative in $breakdown").isGreaterThanOrEqualTo(BigDecimal.ZERO)
        }

        assertThat(breakdown.customerDiscount)
            .`as`("customer discount is at most 10 %% of the subtotal (+ half a cent of rounding) in %s", breakdown)
            .isLessThanOrEqualTo(breakdown.subtotal * MAX_CUSTOMER_RATE + HALF_CENT)

        assertThat(breakdown.volumeDiscount)
            .`as`("volume discount is at most 5 %% of the amount after customer discount (+ half a cent of rounding) in %s", breakdown)
            .isLessThanOrEqualTo((breakdown.subtotal - breakdown.customerDiscount) * MAX_VOLUME_RATE + HALF_CENT)

        val feesByStatus = CustomerStatus.entries.associateWith { OrderPricing.price(it, zone, listOf(line)).shippingFee }
        assertThat(feesByStatus.values.distinct())
            .`as`("shipping fee does not depend on the customer status: %s", feesByStatus)
            .hasSize(1)

        if (zone == ShippingZone.FRANCE && breakdown.subtotal > FREE_SHIPPING_THRESHOLD) {
            assertThat(breakdown.shippingFee)
                .`as`("shipping is free in France when the subtotal is above 150 in %s", breakdown)
                .isEqualByComparingTo(BigDecimal.ZERO)
        }
    }

    companion object {

        private val MAX_CUSTOMER_RATE = BigDecimal("0.10")
        private val MAX_VOLUME_RATE = BigDecimal("0.05")
        private val FREE_SHIPPING_THRESHOLD = BigDecimal("150")

        // HALF_UP rounding to the cent may exceed the exact rate by at most half a cent (e.g. 5.005 -> 5.01, CA27).
        private val HALF_CENT = BigDecimal("0.005")

        // 11 lines x 3 statuses x 3 zones = 99 cases, around the thresholds and roundings of the story.
        private val lines = listOf(
            PricingLine(1, BigDecimal("0.01"), BigDecimal("0.001")),
            PricingLine(1, BigDecimal("10.10"), BigDecimal("0.500")),
            PricingLine(3, BigDecimal("33.33"), BigDecimal("0.333")),
            PricingLine(1, BigDecimal("100.00"), BigDecimal("1.000")),
            PricingLine(1, BigDecimal("100.10"), BigDecimal("1.001")),
            PricingLine(1, BigDecimal("105.27"), BigDecimal("2.000")),
            PricingLine(1, BigDecimal("111.12"), BigDecimal("2.001")),
            PricingLine(1, BigDecimal("150.00"), BigDecimal("2.500")),
            PricingLine(1, BigDecimal("150.01"), BigDecimal("2.500")),
            PricingLine(2, BigDecimal("80.00"), BigDecimal("1.500")),
            PricingLine(1, BigDecimal("999.99"), BigDecimal("12.345")),
        )

        @JvmStatic
        fun combinations(): List<Arguments> =
            CustomerStatus.entries.flatMap { status ->
                ShippingZone.entries.flatMap { zone -> lines.map { line -> arguments(status, zone, line) } }
            }
    }
}
