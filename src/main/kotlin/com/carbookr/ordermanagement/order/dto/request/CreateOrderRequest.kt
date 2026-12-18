package com.carbookr.ordermanagement.order.dto.request

import com.carbookr.ordermanagement.order.enums.ShippingZone
import com.carbookr.ordermanagement.order.validation.UniqueProductIds
import com.carbookr.ordermanagement.shared.ValidationMessages
import jakarta.validation.Valid
import jakarta.validation.constraints.NotEmpty
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Positive

/**
 * Body of `POST /orders`. Fields are nullable so that missing values are reported by Bean Validation;
 * messages are explicit so that they stay in English whatever the locale.
 */
data class CreateOrderRequest(
    @field:NotNull(message = ValidationMessages.REQUIRED)
    @field:Positive(message = ValidationMessages.MUST_BE_POSITIVE)
    val customerId: Long?,
    @field:NotNull(message = ValidationMessages.REQUIRED)
    val shippingZone: ShippingZone?,
    @field:NotEmpty(message = ValidationMessages.AT_LEAST_ONE_LINE)
    @field:UniqueProductIds
    @field:Valid
    val lines: List<CreateOrderLineRequest>?,
)

data class CreateOrderLineRequest(
    @field:NotNull(message = ValidationMessages.REQUIRED)
    @field:Positive(message = ValidationMessages.MUST_BE_POSITIVE)
    val productId: Long?,
    @field:NotNull(message = ValidationMessages.REQUIRED)
    @field:Positive(message = ValidationMessages.MUST_BE_POSITIVE)
    val quantity: Int?,
)
