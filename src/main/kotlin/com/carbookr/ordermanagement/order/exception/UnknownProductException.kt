package com.carbookr.ordermanagement.order.exception

import com.carbookr.ordermanagement.shared.BusinessException
import org.springframework.http.HttpStatus

/** A product of the request body does not exist in the catalog. */
class UnknownProductException(productId: Long) : BusinessException(
    status = HttpStatus.UNPROCESSABLE_CONTENT,
    code = "UNKNOWN_PRODUCT",
    message = "Unknown product $productId",
    properties = mapOf("productId" to productId),
)
