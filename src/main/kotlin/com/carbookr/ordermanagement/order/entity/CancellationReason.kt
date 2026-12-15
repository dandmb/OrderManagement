package com.carbookr.ordermanagement.order.entity

/** Why an order ended as CANCELLED (A6). */
enum class CancellationReason {
    CUSTOMER_REQUEST,
    RESERVATION_EXPIRED,
}
