package com.carbookr.ordermanagement.order.exception

import com.carbookr.ordermanagement.shared.BusinessException
import java.time.Instant

/** The order was created 24 hours ago or more: it can no longer be cancelled. */
class CancellationWindowExpiredException(orderId: Long, windowEnd: Instant) :
    BusinessException(
        code = "CANCELLATION_WINDOW_EXPIRED",
        message = "Order $orderId can no longer be cancelled: the 24-hour cancellation window ended at $windowEnd.",
        properties = mapOf("orderId" to orderId),
    )
