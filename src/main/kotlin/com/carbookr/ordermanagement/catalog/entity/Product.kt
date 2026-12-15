package com.carbookr.ordermanagement.catalog.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.math.BigDecimal

/** Catalog product (A8). The stock is only changed through the atomic update of the repository (A13). */
@Entity
@Table(name = "product")
class Product(
    @Id
    val id: Long,

    @Column(nullable = false)
    val name: String,

    @Column(name = "unit_price", nullable = false)
    val unitPrice: BigDecimal,

    @Column(name = "unit_weight_kg", nullable = false)
    val unitWeightKg: BigDecimal,

    @Column(name = "stock_quantity", nullable = false)
    val stockQuantity: Int,
)
