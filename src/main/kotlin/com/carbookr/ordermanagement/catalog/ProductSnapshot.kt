package com.carbookr.ordermanagement.catalog

import java.math.BigDecimal

/** Public view of a catalog product for the other modules (A8: price and weight are copied by the order). */
data class ProductSnapshot(
    val id: Long,
    val name: String,
    val unitPrice: BigDecimal,
    val unitWeightKg: BigDecimal,
)
