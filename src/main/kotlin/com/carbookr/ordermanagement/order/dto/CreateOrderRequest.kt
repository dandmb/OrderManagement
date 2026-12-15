package com.carbookr.ordermanagement.order.dto

import com.carbookr.ordermanagement.order.pricing.ShippingZone
import jakarta.validation.Valid
import jakarta.validation.constraints.NotEmpty
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Positive

private const val REQUIRED = "is required"
private const val POSITIVE = "must be greater than 0"

/**
 * Body of `POST /orders` (C1). Fields are nullable so that missing values are reported by Bean Validation;
 * messages are explicit so that they stay in English whatever the locale (C11).
 */
data class CreateOrderRequest(
    @field:NotNull(message = REQUIRED)
    @field:Positive(message = POSITIVE)
    val customerId: Long?,

    @field:NotNull(message = REQUIRED)
    val shippingZone: ShippingZone?,

    @field:NotEmpty(message = "must contain at least one line")
    @field:UniqueProductIds
    @field:Valid
    val lines: List<CreateOrderLineRequest>?,
)

data class CreateOrderLineRequest(
    @field:NotNull(message = REQUIRED)
    @field:Positive(message = POSITIVE)
    val productId: Long?,

    @field:NotNull(message = REQUIRED)
    @field:Positive(message = POSITIVE)
    val quantity: Int?,
)
