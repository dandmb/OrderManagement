package com.carbookr.ordermanagement.order.exception

import com.carbookr.ordermanagement.shared.BusinessException

/** The customer of the request body does not exist. */
class UnknownCustomerException(customerId: Long) :
    BusinessException(
        code = "UNKNOWN_CUSTOMER",
        message = "Unknown customer $customerId",
        properties = mapOf("customerId" to customerId),
    )
