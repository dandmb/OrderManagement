package com.carbookr.ordermanagement.order.controller

import com.carbookr.ordermanagement.order.dto.CreateOrderLineRequest
import com.carbookr.ordermanagement.order.dto.CreateOrderRequest
import com.carbookr.ordermanagement.order.service.NewOrder
import com.carbookr.ordermanagement.order.service.NewOrderLine

/** Maps a request already validated by Bean Validation: the service never depends on the input DTO. */
internal fun CreateOrderRequest.toNewOrder() = NewOrder(
    customerId = checkNotNull(customerId),
    shippingZone = checkNotNull(shippingZone),
    lines = checkNotNull(lines).map { it.toNewOrderLine() },
)

private fun CreateOrderLineRequest.toNewOrderLine() =
    NewOrderLine(productId = checkNotNull(productId), quantity = checkNotNull(quantity))
