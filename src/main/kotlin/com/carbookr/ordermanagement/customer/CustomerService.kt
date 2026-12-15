package com.carbookr.ordermanagement.customer

import com.carbookr.ordermanagement.customer.repository.CustomerRepository
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/** Public API of the customer module. */
@Service
@Transactional(readOnly = true)
class CustomerService(private val customerRepository: CustomerRepository) {

    /** Returns the customer, or null when it does not exist. */
    fun findCustomer(id: Long): CustomerSnapshot? =
        customerRepository.findByIdOrNull(id)?.let { CustomerSnapshot(it.id, it.status) }
}
