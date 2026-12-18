package com.carbookr.ordermanagement.order.entity

import com.carbookr.ordermanagement.customer.CustomerStatus
import com.carbookr.ordermanagement.order.enums.CancellationReason
import com.carbookr.ordermanagement.order.enums.OrderStatus
import com.carbookr.ordermanagement.order.enums.ShippingZone
import com.carbookr.ordermanagement.order.exception.CancellationWindowExpiredException
import com.carbookr.ordermanagement.order.exception.InvalidOrderStatusException
import com.carbookr.ordermanagement.order.exception.ReservationExpiredException
import com.carbookr.ordermanagement.order.pricing.OrderPricing
import com.carbookr.ordermanagement.order.pricing.PriceBreakdown
import jakarta.persistence.CascadeType
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.OneToMany
import jakarta.persistence.OrderBy
import jakarta.persistence.Table
import jakarta.persistence.Version
import java.math.BigDecimal
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit

@Entity
@Table(name = "orders")
class Order private constructor(
    @Column(name = "customer_id", nullable = false, updatable = false)
    val customerId: Long,
    @Enumerated(EnumType.STRING)
    @Column(name = "customer_status", nullable = false, updatable = false)
    val customerStatus: CustomerStatus,
    @Enumerated(EnumType.STRING)
    @Column(name = "shipping_zone", nullable = false, updatable = false)
    val shippingZone: ShippingZone,
    amount: PriceBreakdown,
    @Column(name = "created_at", nullable = false, updatable = false)
    val createdAt: Instant,
    reservationExpiresAt: Instant,
) {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null

    // Status, deadline and cancellation reason only change through the transitions below (protected: JPA proxies).
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    var status: OrderStatus = OrderStatus.PENDING
        protected set

    /** End of the stock reservation, as stored (microseconds); only set while PENDING: null once confirmed or cancelled. */
    @Column(name = "reservation_expires_at")
    var reservationExpiresAt: Instant? = reservationExpiresAt
        protected set

    /** Null unless the order is CANCELLED. */
    @Enumerated(EnumType.STRING)
    @Column(name = "cancellation_reason")
    var cancellationReason: CancellationReason? = null
        protected set

    @Column(nullable = false, updatable = false)
    private val subtotal: BigDecimal = amount.subtotal

    @Column(name = "customer_discount", nullable = false, updatable = false)
    private val customerDiscount: BigDecimal = amount.customerDiscount

    @Column(name = "volume_discount", nullable = false, updatable = false)
    private val volumeDiscount: BigDecimal = amount.volumeDiscount

    @Column(name = "shipping_fee", nullable = false, updatable = false)
    private val shippingFee: BigDecimal = amount.shippingFee

    @Column(nullable = false, updatable = false)
    private val total: BigDecimal = amount.total

    @Version
    @Column(nullable = false)
    private val version: Long = 0

    @OneToMany(mappedBy = "order", cascade = [CascadeType.PERSIST])
    @OrderBy("productId ASC")
    private val orderLines: MutableList<OrderLine> = mutableListOf()

    val lines: List<OrderLine> get() = orderLines

    /** Amounts stored at creation, never recomputed: a later catalog or customer change does not alter them. */
    val amount: PriceBreakdown get() = PriceBreakdown(subtotal, customerDiscount, volumeDiscount, shippingFee, total)

    /** PENDING -> CONFIRMED strictly before the stored deadline, which is cleared; a refusal changes nothing. */
    fun confirm(now: Instant) {
        if (status != OrderStatus.PENDING) {
            throw if (cancellationReason == CancellationReason.RESERVATION_EXPIRED) {
                reservationExpiredException()
            } else {
                InvalidOrderStatusException(savedId(), status, "only a PENDING order can be confirmed")
            }
        }
        if (!now.isBefore(checkNotNull(reservationExpiresAt))) throw reservationExpiredException()
        status = OrderStatus.CONFIRMED
        reservationExpiresAt = null
    }

    /** PENDING or CONFIRMED -> CANCELLED by the customer within 24 hours of creation; a refusal changes nothing. */
    fun cancel(now: Instant) {
        if (status == OrderStatus.CANCELLED) {
            throw InvalidOrderStatusException(savedId(), status, "only a PENDING or CONFIRMED order can be cancelled")
        }
        val windowEnd = createdAt + CANCELLATION_WINDOW
        if (!now.isBefore(windowEnd)) throw CancellationWindowExpiredException(savedId(), windowEnd)
        status = OrderStatus.CANCELLED
        cancellationReason = CancellationReason.CUSTOMER_REQUEST
        reservationExpiresAt = null
    }

    /** PENDING -> CANCELLED as expired once the stored deadline is reached; any other case is a programming error. */
    fun expire(now: Instant) {
        check(status == OrderStatus.PENDING) { "order $id is $status: only a PENDING order can expire" }
        val deadline = checkNotNull(reservationExpiresAt)
        check(!now.isBefore(deadline)) { "order $id cannot expire before its deadline $deadline" }
        status = OrderStatus.CANCELLED
        cancellationReason = CancellationReason.RESERVATION_EXPIRED
        reservationExpiresAt = null
    }

    /** The deadline is derived from the creation: it is null once the order is no longer PENDING. */
    private fun reservationExpiredException() = ReservationExpiredException(savedId(), createdAt + RESERVATION_DURATION)

    private fun savedId(): Long = checkNotNull(id) { "order must be persisted" }

    companion object {

        /** Stock reservation length, identical for every customer status. */
        val RESERVATION_DURATION: Duration = Duration.ofMinutes(15)

        /** A customer can cancel an order until 24 hours after its creation, excluded. */
        private val CANCELLATION_WINDOW: Duration = Duration.ofHours(24)

        /** A PENDING order priced from its [lines], kept by ascending product id, reserved for 15 minutes. */
        fun create(
            customerId: Long,
            customerStatus: CustomerStatus,
            shippingZone: ShippingZone,
            lines: List<OrderLine>,
            now: Instant,
        ): Order {
            require(lines.isNotEmpty()) { "an order needs at least one line" }

            // Lines are kept by ascending product id: a stable order in the responses.
            val sortedLines = lines.sortedBy { it.productId }
            val amount = OrderPricing.price(customerStatus, shippingZone, sortedLines.map { it.toPricingLine() })
            // PostgreSQL stores microseconds: truncating keeps the response equal to the persisted value.
            val createdAt = now.truncatedTo(ChronoUnit.MICROS)

            val order = Order(
                customerId = customerId,
                customerStatus = customerStatus,
                shippingZone = shippingZone,
                amount = amount,
                createdAt = createdAt,
                reservationExpiresAt = createdAt + RESERVATION_DURATION,
            )
            sortedLines.forEach { it.attachTo(order) }
            order.orderLines.addAll(sortedLines)
            return order
        }
    }
}
