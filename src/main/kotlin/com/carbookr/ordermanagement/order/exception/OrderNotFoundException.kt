package com.carbookr.ordermanagement.order.exception

import com.carbookr.ordermanagement.shared.BusinessException
import org.springframework.http.HttpStatus

/** No order has the requested identifier (C13). */
class OrderNotFoundException(orderId: Long) : BusinessException(
    status = HttpStatus.NOT_FOUND,
    code = "ORDER_NOT_FOUND",
    message = "Order $orderId not found",
    properties = mapOf("orderId" to orderId),
)
