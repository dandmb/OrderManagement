package com.carbookr.ordermanagement.order.exception

import com.carbookr.ordermanagement.shared.BusinessException
import org.springframework.http.HttpStatus
import java.time.Instant

/** The stock reservation of the order is over: it can no longer be confirmed (A6, C15b). */
class ReservationExpiredException(orderId: Long, reservationExpiresAt: Instant) : BusinessException(
    status = HttpStatus.CONFLICT,
    code = "RESERVATION_EXPIRED",
    message = "Order $orderId can no longer be confirmed: its stock reservation expired at $reservationExpiresAt.",
    properties = mapOf("orderId" to orderId),
)
