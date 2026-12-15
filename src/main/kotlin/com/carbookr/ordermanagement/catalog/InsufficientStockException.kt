package com.carbookr.ordermanagement.catalog

import com.carbookr.ordermanagement.shared.BusinessException
import org.springframework.http.HttpStatus

/** The stock of a product cannot cover the requested quantity (C6). */
class InsufficientStockException(
    val productId: Long,
    val requestedQuantity: Int,
    val availableQuantity: Int,
) : BusinessException(
    status = HttpStatus.CONFLICT,
    code = "INSUFFICIENT_STOCK",
    message = "Insufficient stock for product $productId: requested $requestedQuantity, available $availableQuantity",
    properties = mapOf(
        "productId" to productId,
        "requestedQuantity" to requestedQuantity,
        "availableQuantity" to availableQuantity,
    ),
)
