package com.carbookr.ordermanagement.customer.entity

import com.carbookr.ordermanagement.customer.CustomerStatus
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Table

/** Reference data managed by Flyway (A8): read-only for the application. */
@Entity
@Table(name = "customer")
class Customer(
    @Id
    val id: Long,

    @Column(nullable = false)
    val name: String,

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    val status: CustomerStatus,
)
