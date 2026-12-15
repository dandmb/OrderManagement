package com.carbookr.ordermanagement.order.exception

import com.carbookr.ordermanagement.shared.BusinessException
import org.springframework.http.HttpStatus

/** The customer of the request body does not exist (C5). */
class UnknownCustomerException(customerId: Long) : BusinessException(
    status = HttpStatus.UNPROCESSABLE_CONTENT,
    code = "UNKNOWN_CUSTOMER",
    message = "Unknown customer $customerId",
    properties = mapOf("customerId" to customerId),
)
