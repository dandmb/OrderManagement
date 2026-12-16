package com.carbookr.ordermanagement.order.entity

import com.carbookr.ordermanagement.customer.CustomerStatus
import com.carbookr.ordermanagement.order.exception.CancellationWindowExpiredException
import com.carbookr.ordermanagement.order.exception.InvalidOrderStatusException
import com.carbookr.ordermanagement.order.exception.ReservationExpiredException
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
import java.time.temporal.ChronoUnit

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

    // --- Confirmation (C15, C15b) -----------------------------------------------------------------------------------

    /** A saved order: refusals name the order id, assigned by the database. */
    private fun saved(order: Order, id: Long = 7): Order {
        Order::class.java.getDeclaredField("id").apply { isAccessible = true }.set(order, id)
        return order
    }

    @Test
    fun `a new order has no cancellation reason`() {
        assertThat(create().cancellationReason).isNull()
    }

    @ParameterizedTest(name = "created {0}, confirmed {1}")
    @CsvSource(
        "2026-12-15T10:00:00Z,           2026-12-15T10:05:00Z",
        "2026-12-15T10:00:00Z,           2026-12-15T10:14:59.999999Z",
        "2026-12-15T10:00:00Z,           2026-12-15T10:14:59.999999999Z",
        "2026-12-15T10:00:00.123456789Z, 2026-12-15T10:15:00.123455999Z",
    )
    fun `a pending order confirmed before its deadline becomes confirmed and loses its deadline`(createdAt: String, confirmedAt: String) {
        val order = saved(create(at = Instant.parse(createdAt)))

        order.confirm(Instant.parse(confirmedAt))

        assertThat(order.status).isEqualTo(OrderStatus.CONFIRMED)
        assertThat(order.reservationExpiresAt).isNull()
        assertThat(order.cancellationReason).isNull()
        assertThat(order.createdAt).isEqualTo(Instant.parse(createdAt).truncatedTo(ChronoUnit.MICROS))
    }

    @ParameterizedTest(name = "created {0}, confirmed {1}")
    @CsvSource(
        // Exactly 15 minutes: refused (K2).
        "2026-12-15T10:00:00Z,           2026-12-15T10:15:00Z,              2026-12-15T10:15:00Z",
        "2026-12-15T10:00:00Z,           2026-12-15T10:15:00.000001Z,       2026-12-15T10:15:00Z",
        "2026-12-15T10:00:00Z,           2026-12-15T10:20:00Z,              2026-12-15T10:15:00Z",
        // Q10: judged on the stored deadline (10:15:00.123456), not on the nanoseconds of the creation instant.
        "2026-12-15T10:00:00.123456789Z, 2026-12-15T10:15:00.123456500Z, 2026-12-15T10:15:00.123456Z",
    )
    fun `a pending order confirmed at or after its deadline is refused as expired and left unchanged`(
        createdAt: String,
        confirmedAt: String,
        deadline: String,
    ) {
        val order = saved(create(at = Instant.parse(createdAt)))

        assertThatThrownBy { order.confirm(Instant.parse(confirmedAt)) }
            .isInstanceOf(ReservationExpiredException::class.java)
            .hasMessage("Order 7 can no longer be confirmed: its stock reservation expired at $deadline.")
        assertThat(order.status).isEqualTo(OrderStatus.PENDING)
        assertThat(order.cancellationReason).isNull()
        assertThat(order.reservationExpiresAt).isEqualTo(Instant.parse(deadline))
    }

    @ParameterizedTest(name = "confirmed again at {0}")
    @CsvSource("2026-12-15T10:06:00Z", "2026-12-15T10:30:00Z")
    fun `confirming a confirmed order is refused with its current status, even after the original deadline`(now: String) {
        val order = saved(create())
        order.confirm(Instant.parse("2026-12-15T10:05:00Z"))

        assertThatThrownBy { order.confirm(Instant.parse(now)) }
            .isInstanceOf(InvalidOrderStatusException::class.java)
            .hasMessage("Order 7 is CONFIRMED: only a PENDING order can be confirmed.")
            .extracting { (it as InvalidOrderStatusException).properties }
            .isEqualTo(mapOf("orderId" to 7L, "currentStatus" to "CONFIRMED"))
        assertThat(order.status).isEqualTo(OrderStatus.CONFIRMED)
        assertThat(order.reservationExpiresAt).isNull()
    }

    /** Cancelled as expired by the job (CTT-17): deadline cleared (C16b). */
    private fun cancelledAsExpired(order: Order): Order {
        order.expire(order.createdAt + Order.RESERVATION_DURATION)
        return order
    }

    @ParameterizedTest(name = "confirmed at {0}")
    @CsvSource("2026-12-15T10:05:00Z", "2026-12-15T10:30:00Z")
    fun `confirming an order cancelled as expired is refused as expired, the deadline computed from the creation`(now: String) {
        val order = cancelledAsExpired(saved(create(at = Instant.parse("2026-12-15T10:00:00.123456Z"))))

        assertThatThrownBy { order.confirm(Instant.parse(now)) }
            .isInstanceOf(ReservationExpiredException::class.java)
            .hasMessage("Order 7 can no longer be confirmed: its stock reservation expired at 2026-12-15T10:15:00.123456Z.")
        assertThat(order.status).isEqualTo(OrderStatus.CANCELLED)
        assertThat(order.cancellationReason).isEqualTo(CancellationReason.RESERVATION_EXPIRED)
        assertThat(order.reservationExpiresAt).isNull()
    }

    @Test
    fun `confirming an order cancelled by its customer is refused with its current status`() {
        val order = saved(create())
        order.cancel(Instant.parse("2026-12-15T10:05:00Z"))

        assertThatThrownBy { order.confirm(Instant.parse("2026-12-15T10:06:00Z")) }
            .isInstanceOf(InvalidOrderStatusException::class.java)
            .hasMessage("Order 7 is CANCELLED: only a PENDING order can be confirmed.")
    }

    // --- Cancellation (C16, C16b) -----------------------------------------------------------------------------------

    @ParameterizedTest(name = "created {0}, confirmed: {1}, cancelled {2}")
    @CsvSource(
        "2026-12-15T10:00:00Z,           false, 2026-12-15T10:05:00Z",
        // L4: reservation expired but not processed by the job, the window is still open.
        "2026-12-15T10:00:00Z,           false, 2026-12-15T10:20:00Z",
        "2026-12-15T10:00:00Z,           false, 2026-12-16T09:59:59.999999Z",
        "2026-12-15T10:00:00Z,           true,  2026-12-15T10:30:00Z",
        "2026-12-15T10:00:00Z,           true,  2026-12-16T09:59:59.999999999Z",
        // L2: judged on the stored creation instant (10:00:00.123456), not on its nanoseconds.
        "2026-12-15T10:00:00.123456789Z, false, 2026-12-16T10:00:00.123455999Z",
    )
    fun `a pending or confirmed order cancelled within 24 hours is cancelled by its customer and loses its deadline`(
        createdAt: String,
        confirmed: Boolean,
        cancelledAt: String,
    ) {
        val order = saved(create(at = Instant.parse(createdAt)))
        if (confirmed) order.confirm(Instant.parse(createdAt).plusSeconds(60))

        order.cancel(Instant.parse(cancelledAt))

        assertThat(order.status).isEqualTo(OrderStatus.CANCELLED)
        assertThat(order.cancellationReason).isEqualTo(CancellationReason.CUSTOMER_REQUEST)
        assertThat(order.reservationExpiresAt).isNull()
    }

    @ParameterizedTest(name = "created {0}, confirmed: {1}, cancelled {2}")
    @CsvSource(
        // Exactly 24 hours: refused (A10).
        "2026-12-15T10:00:00Z,           false, 2026-12-16T10:00:00Z,           2026-12-16T10:00:00Z",
        "2026-12-15T10:00:00Z,           true,  2026-12-16T10:00:00Z,           2026-12-16T10:00:00Z",
        "2026-12-15T10:00:00Z,           false, 2026-12-16T10:00:00.000001Z,    2026-12-16T10:00:00Z",
        "2026-12-15T10:00:00Z,           true,  2026-12-20T08:00:00Z,           2026-12-16T10:00:00Z",
        "2026-12-15T10:00:00.123456789Z, false, 2026-12-16T10:00:00.123456500Z, 2026-12-16T10:00:00.123456Z",
    )
    fun `a cancellation at or after 24 hours is refused and leaves the order unchanged`(
        createdAt: String,
        confirmed: Boolean,
        cancelledAt: String,
        windowEnd: String,
    ) {
        val order = saved(create(at = Instant.parse(createdAt)))
        if (confirmed) order.confirm(Instant.parse(createdAt).plusSeconds(60))
        val statusBefore = order.status
        val deadlineBefore = order.reservationExpiresAt

        assertThatThrownBy { order.cancel(Instant.parse(cancelledAt)) }
            .isInstanceOf(CancellationWindowExpiredException::class.java)
            .hasMessage("Order 7 can no longer be cancelled: the 24-hour cancellation window ended at $windowEnd.")
            .extracting { (it as CancellationWindowExpiredException).properties }
            .isEqualTo(mapOf("orderId" to 7L))
        assertThat(order.status).isEqualTo(statusBefore)
        assertThat(order.cancellationReason).isNull()
        assertThat(order.reservationExpiresAt).isEqualTo(deadlineBefore)
    }

    @ParameterizedTest(name = "expired by the job: {0}, cancelled again at {1}")
    @CsvSource(
        "false, 2026-12-15T10:30:00Z",
        "false, 2026-12-16T10:00:00Z",
        "true,  2026-12-15T10:30:00Z",
        "true,  2026-12-16T10:00:00Z",
    )
    fun `cancelling a cancelled order is refused with its status before the window is checked`(expiredByJob: Boolean, now: String) {
        val order = saved(create())
        if (expiredByJob) cancelledAsExpired(order) else order.cancel(Instant.parse("2026-12-15T10:05:00Z"))
        val reasonBefore = order.cancellationReason

        assertThatThrownBy { order.cancel(Instant.parse(now)) }
            .isInstanceOf(InvalidOrderStatusException::class.java)
            .hasMessage("Order 7 is CANCELLED: only a PENDING or CONFIRMED order can be cancelled.")
            .extracting { (it as InvalidOrderStatusException).properties }
            .isEqualTo(mapOf("orderId" to 7L, "currentStatus" to "CANCELLED"))
        assertThat(order.status).isEqualTo(OrderStatus.CANCELLED)
        assertThat(order.cancellationReason).isEqualTo(reasonBefore)
        assertThat(order.reservationExpiresAt).isNull()
    }

    // --- Expiration by the job (C17-J4, C16b) -----------------------------------------------------------------------

    @ParameterizedTest(name = "created {0}, expired {1}")
    @CsvSource(
        // Exactly 15 minutes: expired (K2).
        "2026-12-15T10:00:00Z,           2026-12-15T10:15:00Z",
        "2026-12-15T10:00:00Z,           2026-12-15T10:20:00Z",
        // Judged on the stored deadline (10:15:00.123456), not on the nanoseconds of the creation instant.
        "2026-12-15T10:00:00.123456789Z, 2026-12-15T10:15:00.123456Z",
    )
    fun `a pending order expired at or after its deadline is cancelled as expired and loses its deadline`(createdAt: String, now: String) {
        val order = saved(create(at = Instant.parse(createdAt)))

        order.expire(Instant.parse(now))

        assertThat(order.status).isEqualTo(OrderStatus.CANCELLED)
        assertThat(order.cancellationReason).isEqualTo(CancellationReason.RESERVATION_EXPIRED)
        assertThat(order.reservationExpiresAt).isNull()
    }

    @ParameterizedTest(name = "created {0}, expired {1}")
    @CsvSource(
        "2026-12-15T10:00:00Z,           2026-12-15T10:14:59.999999Z",
        "2026-12-15T10:00:00Z,           2026-12-15T10:14:59.999999999Z",
        "2026-12-15T10:00:00.123456789Z, 2026-12-15T10:15:00.123455999Z",
    )
    fun `expiring a pending order before its deadline is a programming error and leaves it unchanged`(createdAt: String, now: String) {
        val order = saved(create(at = Instant.parse(createdAt)))
        val deadline = order.reservationExpiresAt

        assertThatThrownBy { order.expire(Instant.parse(now)) }.isInstanceOf(IllegalStateException::class.java)
        assertThat(order.status).isEqualTo(OrderStatus.PENDING)
        assertThat(order.cancellationReason).isNull()
        assertThat(order.reservationExpiresAt).isEqualTo(deadline)
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource("confirmed", "cancelled by the customer", "already expired")
    fun `expiring an order that is no longer pending is a programming error and leaves it unchanged`(previous: String) {
        val order = saved(create())
        when (previous) {
            "confirmed" -> order.confirm(Instant.parse("2026-12-15T10:05:00Z"))
            "cancelled by the customer" -> order.cancel(Instant.parse("2026-12-15T10:05:00Z"))
            else -> order.expire(Instant.parse("2026-12-15T10:15:00Z"))
        }
        val statusBefore = order.status
        val reasonBefore = order.cancellationReason

        assertThatThrownBy { order.expire(Instant.parse("2026-12-15T10:30:00Z")) }.isInstanceOf(IllegalStateException::class.java)
        assertThat(order.status).isEqualTo(statusBefore)
        assertThat(order.cancellationReason).isEqualTo(reasonBefore)
        assertThat(order.reservationExpiresAt).isNull()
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
