package com.carbookr.ordermanagement.order.entity

/** Order lifecycle (A6): no extra status, an expired reservation ends as CANCELLED. */
enum class OrderStatus {
    PENDING,
    CONFIRMED,
    CANCELLED,
}
