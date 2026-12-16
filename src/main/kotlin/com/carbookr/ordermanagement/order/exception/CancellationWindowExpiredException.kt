package com.carbookr.ordermanagement.order.exception

import com.carbookr.ordermanagement.shared.BusinessException
import org.springframework.http.HttpStatus
import java.time.Instant

/** The order was created 24 hours ago or more: it can no longer be cancelled (A10, C16-L2). */
class CancellationWindowExpiredException(orderId: Long, windowEnd: Instant) : BusinessException(
    status = HttpStatus.CONFLICT,
    code = "CANCELLATION_WINDOW_EXPIRED",
    message = "Order $orderId can no longer be cancelled: the 24-hour cancellation window ended at $windowEnd.",
    properties = mapOf("orderId" to orderId),
)
