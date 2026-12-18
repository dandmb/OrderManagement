package com.carbookr.ordermanagement.order.exception

import com.carbookr.ordermanagement.shared.BusinessException

/** A product of the request body does not exist in the catalog. */
class UnknownProductException(productId: Long) :
    BusinessException(
        code = "UNKNOWN_PRODUCT",
        message = "Unknown product $productId",
        properties = mapOf("productId" to productId),
    )
