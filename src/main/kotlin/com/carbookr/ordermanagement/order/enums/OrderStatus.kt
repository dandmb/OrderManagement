package com.carbookr.ordermanagement.order.enums

/** Order lifecycle: no extra status, an expired reservation ends as CANCELLED. */
enum class OrderStatus {
    PENDING,
    CONFIRMED,
    CANCELLED,
}
