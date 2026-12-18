package com.carbookr.ordermanagement.order.service

import com.carbookr.ordermanagement.catalog.StockService
import com.carbookr.ordermanagement.order.repository.OrderRepository
import io.micrometer.core.instrument.Counter
import io.micrometer.core.instrument.MeterRegistry
import io.micrometer.core.instrument.Timer
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty
import org.springframework.dao.DataAccessResourceFailureException
import org.springframework.data.domain.Limit
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import org.springframework.transaction.CannotCreateTransactionException
import org.springframework.transaction.support.TransactionTemplate
import java.time.Clock
import java.time.Instant

/**
 * Cancels the PENDING orders whose 15-minute reservation expired and gives their stock back.
 * Each order is expired in its own transaction: a failure only rolls back that order.
 * Enabled unless `orders.expiration.enabled=false` (disabled in tests, which call it directly with a controlled clock).
 * Metrics: `orders.reservations.expired` (expired orders) and `orders.reservation.expiry.pass` (duration of a pass).
 */
@Component
@ConditionalOnBooleanProperty(name = ["orders.expiration.enabled"], matchIfMissing = true)
class ReservationExpiryJob(
    private val orderRepository: OrderRepository,
    private val stockService: StockService,
    private val transactionTemplate: TransactionTemplate,
    private val clock: Clock,
    meterRegistry: MeterRegistry,
) {

    private val expiredOrders: Counter = Counter.builder("orders.reservations.expired")
        .description("Pending orders cancelled because their stock reservation expired")
        .register(meterRegistry)

    private val passDuration: Timer = Timer.builder("orders.reservation.expiry.pass")
        .description("Duration of a pass of the reservation expiry job")
        .register(meterRegistry)

    /**
     * One pass: at most [BATCH_SIZE] expired orders, oldest deadline first; the others wait for the next pass.
     * The delay runs from the end of the previous pass: passes never overlap on one instance.
     */
    @Scheduled(fixedDelayString = "\${orders.expiration.fixed-delay}")
    fun expireReservations() = passDuration.record(::expireBatch)

    private fun expireBatch() {
        val now = Instant.now(clock)
        val orderIds = orderRepository.findExpiredPendingIds(now, Limit.of(BATCH_SIZE))
        var expiredCount = 0
        for (orderId in orderIds) {
            try {
                if (transactionTemplate.execute { expire(orderId, now) } == true) expiredCount++
            } catch (exception: RuntimeException) {
                // Connection lost (observed): no connection to open the transaction (CannotCreateTransactionException)
                // or to commit it (DataAccessResourceFailureException). One log line, the next pass resumes.
                if (exception is CannotCreateTransactionException || exception is DataAccessResourceFailureException) {
                    logger.error("Reservation expiry: database unavailable, pass interrupted ({})", exception.toString())
                    break
                }
                logger.error("Reservation expiry: order {} could not be expired", orderId, exception)
            }
        }
        expiredOrders.increment(expiredCount.toDouble())
        if (expiredCount > 0) logger.info("Reservation expiry: {} order(s) cancelled and their stock released", expiredCount)
    }

    /**
     * Locks the order if it is still PENDING and expired; skips it (false) if it is not, or if another transaction
     * holds it (confirmation, cancellation, another pass): SKIP LOCKED never waits, the next pass will see it again.
     */
    private fun expire(orderId: Long, now: Instant): Boolean {
        val order = orderRepository.lockExpiredPending(orderId, now) ?: return false
        order.expire(now)
        stockService.release(order.lines.associate { it.productId to it.quantity })
        return true
    }

    private companion object {
        const val BATCH_SIZE = 100
        val logger = LoggerFactory.getLogger(ReservationExpiryJob::class.java)
    }
}
