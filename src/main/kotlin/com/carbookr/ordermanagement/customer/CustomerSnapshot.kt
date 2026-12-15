package com.carbookr.ordermanagement.customer

/** Public view of a customer for the other modules. */
data class CustomerSnapshot(
    val id: Long,
    val status: CustomerStatus,
)
