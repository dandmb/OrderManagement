package com.carbookr.ordermanagement.order.exception

import com.carbookr.ordermanagement.order.entity.OrderStatus
import com.carbookr.ordermanagement.shared.BusinessException
import org.springframework.http.HttpStatus

/** The order is CONFIRMED or cancelled by its customer: only a PENDING order can be confirmed (C15-K4, Q12). */
class InvalidOrderStatusException(orderId: Long, currentStatus: OrderStatus) : BusinessException(
    status = HttpStatus.CONFLICT,
    code = "INVALID_ORDER_STATUS",
    message = "Order $orderId is $currentStatus: only a PENDING order can be confirmed.",
    properties = mapOf("orderId" to orderId, "currentStatus" to currentStatus.name),
)
