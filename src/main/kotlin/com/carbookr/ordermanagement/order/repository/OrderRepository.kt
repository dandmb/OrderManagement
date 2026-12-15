package com.carbookr.ordermanagement.order.repository

import com.carbookr.ordermanagement.order.entity.Order
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query

interface OrderRepository : JpaRepository<Order, Long> {

    /** Loads the order and its lines in a single query, whatever the number of lines (no N+1). */
    @Query("SELECT o FROM Order o LEFT JOIN FETCH o.orderLines WHERE o.id = :id")
    fun findWithLinesById(id: Long): Order?

    fun countByCustomerId(customerId: Long): Long

    /**
     * Identifiers of one page of the customer's orders, most recent first (A12, C14). Paginated by the database:
     * no collection is fetched here, so LIMIT/OFFSET apply to orders, not to joined lines.
     * Served by the index `orders(customer_id, created_at DESC)`.
     */
    @Query("SELECT o.id FROM Order o WHERE o.customerId = :customerId ORDER BY o.createdAt DESC, o.id DESC")
    fun findPageIdsByCustomerId(customerId: Long, pageable: Pageable): List<Long>

    /** Loads the given orders and their lines in a single query; the result order is unspecified. */
    @Query("SELECT o FROM Order o LEFT JOIN FETCH o.orderLines WHERE o.id IN :ids")
    fun findAllWithLinesByIdIn(ids: Collection<Long>): List<Order>
}
