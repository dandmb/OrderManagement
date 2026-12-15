package com.carbookr.ordermanagement.order.exception

import com.carbookr.ordermanagement.shared.BusinessException
import org.springframework.http.HttpStatus

/** The customer of the URL (`GET /customers/{id}/orders`) does not exist (C5). */
class CustomerNotFoundException(customerId: Long) : BusinessException(
    status = HttpStatus.NOT_FOUND,
    code = "CUSTOMER_NOT_FOUND",
    message = "Customer $customerId not found",
    properties = mapOf("customerId" to customerId),
)
