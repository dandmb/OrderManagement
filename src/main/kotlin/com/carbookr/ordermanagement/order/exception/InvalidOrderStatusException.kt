package com.carbookr.ordermanagement.order.exception

import com.carbookr.ordermanagement.order.entity.OrderStatus
import com.carbookr.ordermanagement.shared.BusinessException
import org.springframework.http.HttpStatus

/**
 * The current status of the order does not allow the requested action (C15-K4, C16-L3, Q12).
 * [allowed] states which statuses the action accepts, e.g. "only a PENDING order can be confirmed".
 */
class InvalidOrderStatusException(orderId: Long, currentStatus: OrderStatus, allowed: String) : BusinessException(
    status = HttpStatus.CONFLICT,
    code = "INVALID_ORDER_STATUS",
    message = "Order $orderId is $currentStatus: $allowed.",
    properties = mapOf("orderId" to orderId, "currentStatus" to currentStatus.name),
)
