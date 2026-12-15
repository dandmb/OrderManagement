package com.carbookr.ordermanagement.order.entity

import com.carbookr.ordermanagement.customer.CustomerStatus
import com.carbookr.ordermanagement.order.pricing.PriceBreakdown
import com.carbookr.ordermanagement.order.pricing.ShippingZone
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.assertj.core.api.Assertions.tuple
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.math.BigDecimal
import java.time.Instant

class OrderTest {

    private val now = Instant.parse("2026-12-15T10:00:00Z")

    private fun line(productId: Long, quantity: Int, unitPrice: String, unitWeightKg: String) =
        OrderLine(productId, quantity, BigDecimal(unitPrice), BigDecimal(unitWeightKg))

    private fun create(
        lines: List<OrderLine> = listOf(line(1, 1, "10.00", "0.100")),
        status: CustomerStatus = CustomerStatus.STANDARD,
        zone: ShippingZone = ShippingZone.FRANCE,
        at: Instant = now,
    ) = Order.create(customerId = 42, customerStatus = status, shippingZone = zone, lines = lines, now = at)

    @Test
    fun `a new order is pending and copies the customer and the shipping zone`() {
        val order = create(status = CustomerStatus.PREMIUM, zone = ShippingZone.EUROPE)

        assertThat(order.status).isEqualTo(OrderStatus.PENDING)
        assertThat(order.customerId).isEqualTo(42)
        assertThat(order.customerStatus).isEqualTo(CustomerStatus.PREMIUM)
        assertThat(order.shippingZone).isEqualTo(ShippingZone.EUROPE)
    }

    @ParameterizedTest(name = "now {0} -> created {1}, expires {2}")
    @CsvSource(
        "2026-12-15T10:00:00Z,           2026-12-15T10:00:00Z,        2026-12-15T10:15:00Z",
        "2027-03-01T23:50:37Z,           2027-03-01T23:50:37Z,        2027-03-02T00:05:37Z",
        "2026-12-15T10:00:00.123456789Z, 2026-12-15T10:00:00.123456Z, 2026-12-15T10:15:00.123456Z",
    )
    fun `stock is reserved for exactly 15 minutes from the creation instant truncated to the microsecond`(
        nowValue: String,
        expectedCreatedAt: String,
        expectedExpiresAt: String,
    ) {
        val order = create(at = Instant.parse(nowValue))

        assertThat(order.createdAt).isEqualTo(Instant.parse(expectedCreatedAt))
        assertThat(order.reservationExpiresAt).isEqualTo(Instant.parse(expectedExpiresAt))
    }

    @Test
    fun `lines are sorted by product id and copy the catalog price and weight`() {
        val order = create(lines = listOf(line(7, 1, "25.00", "0.300"), line(3, 2, "40.00", "0.500")))

        assertThat(order.lines)
            .extracting("productId", "quantity", "unitPrice", "unitWeightKg", "lineAmount")
            .containsExactly(
                tuple(3L, 2, BigDecimal("40.00"), BigDecimal("0.500"), BigDecimal("80.00")),
                tuple(7L, 1, BigDecimal("25.00"), BigDecimal("0.300"), BigDecimal("25.00")),
            )
        assertThat(order.lines).allSatisfy { assertThat(it.order).isSameAs(order) }
    }

    @Test
    fun `the amount is priced from the lines, the customer status and the zone`() {
        val order = create(
            lines = listOf(line(1, 2, "40.00", "0.500"), line(2, 1, "25.00", "0.300")),
            status = CustomerStatus.PREMIUM,
        )

        assertThat(order.amount).isEqualTo(
            PriceBreakdown(
                subtotal = BigDecimal("105.00"),
                customerDiscount = BigDecimal("5.25"),
                volumeDiscount = BigDecimal("0.00"),
                shippingFee = BigDecimal("2.00"),
                total = BigDecimal("101.75"),
            ),
        )
    }

    @Test
    fun `an order needs at least one line`() {
        assertThatThrownBy { create(lines = emptyList()) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessageContaining("at least one line")
    }

    @Test
    fun `an order cannot contain the same product twice`() {
        assertThatThrownBy { create(lines = listOf(line(5, 1, "10.00", "0.100"), line(5, 2, "10.00", "0.100"))) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessageContaining("duplicate product")
    }
}
