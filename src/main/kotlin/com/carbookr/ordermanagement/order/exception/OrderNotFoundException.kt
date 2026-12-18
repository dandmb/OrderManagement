package com.carbookr.ordermanagement.order.exception

import com.carbookr.ordermanagement.shared.BusinessException

/** No order has the requested identifier. */
class OrderNotFoundException(orderId: Long) :
    BusinessException(
        code = "ORDER_NOT_FOUND",
        message = "Order $orderId not found",
        properties = mapOf("orderId" to orderId),
    )
