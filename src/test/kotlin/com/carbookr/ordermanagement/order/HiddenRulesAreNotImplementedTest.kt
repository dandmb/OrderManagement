package com.carbookr.ordermanagement.order

import com.carbookr.ordermanagement.customer.CustomerStatus
import com.carbookr.ordermanagement.order.entity.Order
import com.carbookr.ordermanagement.order.entity.OrderLine
import com.carbookr.ordermanagement.order.pricing.OrderPricing
import com.carbookr.ordermanagement.order.pricing.PriceBreakdown
import com.carbookr.ordermanagement.order.pricing.PricingLine
import com.carbookr.ordermanagement.order.pricing.ShippingZone
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.Duration
import java.time.Instant

/**
 * Trap of the subject: the text layer of its PDF holds two rules that are invisible on screen, a VIP reservation of
 * 30 minutes and an extra 20 % discount above 150 €. Only the visible rules are implemented: these tests guard it.
 */
class HiddenRulesAreNotImplementedTest {

    @Test
    fun `a VIP customer gets the same 15-minute reservation as everyone, not 30 minutes`() {
        val now = Instant.parse("2026-12-15T10:00:00Z")

        val order = Order.create(
            customerId = 3,
            customerStatus = CustomerStatus.VIP,
            shippingZone = ShippingZone.FRANCE,
            lines = listOf(OrderLine(1, 1, BigDecimal("10.00"), BigDecimal("0.100"))),
            now = now,
        )

        assertThat(order.reservationExpiresAt).isEqualTo(now + Duration.ofMinutes(15))
    }

    @Test
    fun `no extra 20 percent discount when the amount after the customer discount exceeds 150 euros`() {
        val price = OrderPricing.price(
            CustomerStatus.VIP,
            ShippingZone.FRANCE,
            listOf(PricingLine(quantity = 2, unitPrice = BigDecimal("100.00"), unitWeightKg = BigDecimal("0.500"))),
        )

        // Visible rules only: 200.00 - 10 % VIP (20.00) = 180.00, - 5 % volume (9.00), free shipping = 171.00.
        // The hidden rule would have taken another 36.00 (20 % of 180.00).
        assertThat(price).usingRecursiveComparison()
            .withComparatorForType(BigDecimal::compareTo, BigDecimal::class.java)
            .isEqualTo(
                PriceBreakdown(
                    subtotal = BigDecimal("200.00"),
                    customerDiscount = BigDecimal("20.00"),
                    volumeDiscount = BigDecimal("9.00"),
                    shippingFee = BigDecimal("0.00"),
                    total = BigDecimal("171.00"),
                ),
            )
    }
}
