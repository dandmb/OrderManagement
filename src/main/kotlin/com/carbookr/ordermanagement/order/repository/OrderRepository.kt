package com.carbookr.ordermanagement.order.repository

import com.carbookr.ordermanagement.order.entity.Order
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query

interface OrderRepository : JpaRepository<Order, Long> {

    /** Loads the order and its lines in a single query, whatever the number of lines (no N+1). */
    @Query("SELECT o FROM Order o LEFT JOIN FETCH o.orderLines WHERE o.id = :id")
    fun findWithLinesById(id: Long): Order?
}
