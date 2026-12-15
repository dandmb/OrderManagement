package com.carbookr.ordermanagement.order.repository

import com.carbookr.ordermanagement.order.entity.Order
import org.springframework.data.jpa.repository.JpaRepository

interface OrderRepository : JpaRepository<Order, Long>
