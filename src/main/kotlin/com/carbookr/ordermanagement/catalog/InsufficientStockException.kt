package com.carbookr.ordermanagement.catalog

import com.carbookr.ordermanagement.shared.BusinessException

/** The stock of a product cannot cover the requested quantity. */
class InsufficientStockException(val productId: Long, val requestedQuantity: Int, val availableQuantity: Int) :
    BusinessException(
        code = "INSUFFICIENT_STOCK",
        message = "Insufficient stock for product $productId: requested $requestedQuantity, available $availableQuantity",
        properties = mapOf(
            "productId" to productId,
            "requestedQuantity" to requestedQuantity,
            "availableQuantity" to availableQuantity,
        ),
    )
