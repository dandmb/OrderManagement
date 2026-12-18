package com.carbookr.ordermanagement.order.repository

import com.carbookr.ordermanagement.order.entity.Order
import jakarta.persistence.LockModeType
import jakarta.persistence.QueryHint
import org.springframework.data.domain.Limit
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query
import org.springframework.data.jpa.repository.QueryHints
import java.time.Instant

interface OrderRepository : JpaRepository<Order, Long> {

    /** Loads the order and its lines in a single query, whatever the number of lines (no N+1). */
    @Query("SELECT o FROM Order o LEFT JOIN FETCH o.orderLines WHERE o.id = :id")
    fun findWithLinesById(id: Long): Order?

    /**
     * The order alone, locked until the end of the transaction; a concurrent holder makes the caller wait.
     * Without its lines: PostgreSQL refuses a lock with a LEFT JOIN; they are loaded lazily afterwards.
     * Under PostgreSQL, Hibernate translates `PESSIMISTIC_WRITE` into `FOR NO KEY UPDATE`.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM Order o WHERE o.id = :id")
    fun findForUpdateById(id: Long): Order?

    fun countByCustomerId(customerId: Long): Long

    /**
     * Identifiers of one page of the customer's orders, most recent first. Paginated by the database:
     * no collection is fetched here, so LIMIT/OFFSET apply to orders, not to joined lines.
     * Served by the index `orders(customer_id, created_at DESC)`.
     */
    @Query("SELECT o.id FROM Order o WHERE o.customerId = :customerId ORDER BY o.createdAt DESC, o.id DESC")
    fun findPageIdsByCustomerId(customerId: Long, pageable: Pageable): List<Long>

    /** Loads the given orders and their lines in a single query; the result order is unspecified. */
    @Query("SELECT o FROM Order o LEFT JOIN FETCH o.orderLines WHERE o.id IN :ids")
    fun findAllWithLinesByIdIn(ids: Collection<Long>): List<Order>

    /**
     * Identifiers of the PENDING orders whose reservation expired at [now] (deadline included), oldest deadline
     * first, read without lock: each order is locked afterwards, in its own transaction.
     * Served by the partial index `orders(reservation_expires_at) WHERE status = 'PENDING'`.
     */
    @Query(
        """
        SELECT o.id FROM Order o WHERE o.status = PENDING AND o.reservationExpiresAt <= :now
        ORDER BY o.reservationExpiresAt, o.id
        """,
    )
    fun findExpiredPendingIds(now: Instant, limit: Limit): List<Long>

    /**
     * The order if it is still PENDING and expired at [now], locked until the end of the transaction; null if it is
     * no longer a candidate or is locked by another transaction (`FOR UPDATE SKIP LOCKED`: never waits).
     * The order is locked alone, without its lines: PostgreSQL refuses FOR UPDATE with a LEFT JOIN.
     * Under PostgreSQL, Hibernate translates `PESSIMISTIC_WRITE` into `FOR NO KEY UPDATE`, equivalent here to
     * `FOR UPDATE`: it blocks the other updates of the order, not the inserts of rows referencing it.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    // Lock timeout -2 means "skip the rows locked by other transactions" (Hibernate `Timeouts.SKIP_LOCKED`).
    @QueryHints(QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2"))
    @Query("SELECT o FROM Order o WHERE o.id = :id AND o.status = PENDING AND o.reservationExpiresAt <= :now")
    fun lockExpiredPending(id: Long, now: Instant): Order?
}
