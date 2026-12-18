package com.carbookr.ordermanagement.order.exception

import com.carbookr.ordermanagement.shared.BusinessException

/** The customer of the URL (`GET /customers/{id}/orders`) does not exist. */
class CustomerNotFoundException(customerId: Long) :
    BusinessException(
        code = "CUSTOMER_NOT_FOUND",
        message = "Customer $customerId not found",
        properties = mapOf("customerId" to customerId),
    )
