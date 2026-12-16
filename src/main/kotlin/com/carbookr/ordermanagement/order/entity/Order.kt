package com.carbookr.ordermanagement.order.entity

import com.carbookr.ordermanagement.customer.CustomerStatus
import com.carbookr.ordermanagement.order.exception.CancellationWindowExpiredException
import com.carbookr.ordermanagement.order.exception.InvalidOrderStatusException
import com.carbookr.ordermanagement.order.exception.ReservationExpiredException
import com.carbookr.ordermanagement.order.pricing.OrderPricing
import com.carbookr.ordermanagement.order.pricing.PriceBreakdown
import com.carbookr.ordermanagement.order.pricing.ShippingZone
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

    /** End of the stock reservation, as stored (microseconds); only set while PENDING: null once confirmed or cancelled (C16b). */
    @Column(name = "reservation_expires_at")
    var reservationExpiresAt: Instant? = reservationExpiresAt
        protected set

    /** Null unless the order is CANCELLED (A6). */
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

    /** Amounts stored at creation, never recomputed (C3). */
    val amount: PriceBreakdown get() = PriceBreakdown(subtotal, customerDiscount, volumeDiscount, shippingFee, total)

    /**
     * PENDING -> CONFIRMED while [now] is before the stored reservation deadline (K2, Q10); the deadline is removed (A5).
     * A refusal is thrown before any change (C15b): a status that cannot be confirmed (K4), unless the order was
     * cancelled as expired, or a reservation whose deadline has passed.
     */
    fun confirm(now: Instant) {
        if (status != OrderStatus.PENDING) {
            throw if (cancellationReason == CancellationReason.RESERVATION_EXPIRED) reservationExpiredException()
                  else InvalidOrderStatusException(savedId(), status, "only a PENDING order can be confirmed")
        }
        if (!now.isBefore(checkNotNull(reservationExpiresAt))) throw reservationExpiredException()
        status = OrderStatus.CONFIRMED
        reservationExpiresAt = null
    }

    /**
     * PENDING or CONFIRMED -> CANCELLED by the customer while [now] is before the stored creation instant + 24 hours
     * (A10, C16). The status is checked before the window (L3); a refusal is thrown before any change (L5).
     * A PENDING order whose reservation expired but was not processed by the job can still be cancelled (L4).
     * The deadline is cleared: no stock stays reserved (C16b). Giving the stock back is the service's job.
     */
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

    /**
     * PENDING -> CANCELLED as expired by the job once [now] has reached the stored reservation deadline (C17-J4, K2);
     * the deadline is cleared (C16b). Giving the stock back is the job's job. The job only expires orders it has
     * locked and checked: any other case is a programming error.
     */
    fun expire(now: Instant) {
        check(status == OrderStatus.PENDING) { "order $id is $status: only a PENDING order can expire" }
        val deadline = checkNotNull(reservationExpiresAt)
        check(!now.isBefore(deadline)) { "order $id cannot expire before its deadline $deadline" }
        status = OrderStatus.CANCELLED
        cancellationReason = CancellationReason.RESERVATION_EXPIRED
        reservationExpiresAt = null
    }

    /** The deadline is derived from the creation: it is null once the order is no longer PENDING (C16b). */
    private fun reservationExpiredException() = ReservationExpiredException(savedId(), createdAt + RESERVATION_DURATION)

    private fun savedId(): Long = checkNotNull(id) { "order must be persisted" }

    companion object {

        /** Stock reservation length, identical for every customer status. */
        val RESERVATION_DURATION: Duration = Duration.ofMinutes(15)

        /** A customer can cancel an order until 24 hours after its creation, excluded (A10). */
        val CANCELLATION_WINDOW: Duration = Duration.ofHours(24)

        fun create(
            customerId: Long,
            customerStatus: CustomerStatus,
            shippingZone: ShippingZone,
            lines: List<OrderLine>,
            now: Instant,
        ): Order {
            require(lines.isNotEmpty()) { "an order needs at least one line" }
            val duplicates = lines.groupBy { it.productId }.filterValues { it.size > 1 }.keys
            require(duplicates.isEmpty()) { "duplicate product(s) in the order: $duplicates" }

            // Lines are kept (and their stock reserved) by ascending product id (C6).
            val sortedLines = lines.sortedBy { it.productId }
            val amount = OrderPricing.price(customerStatus, shippingZone, sortedLines.map { it.toPricingLine() })
            // PostgreSQL stores microseconds: truncating keeps the response equal to the persisted value (C10).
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
