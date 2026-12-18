package com.carbookr.ordermanagement.customer.repository

import com.carbookr.ordermanagement.customer.entity.Customer
import org.springframework.data.jpa.repository.JpaRepository

interface CustomerRepository : JpaRepository<Customer, Long>
