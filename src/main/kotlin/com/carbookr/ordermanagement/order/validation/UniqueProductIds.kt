package com.carbookr.ordermanagement.order.validation

import com.carbookr.ordermanagement.order.dto.request.CreateOrderLineRequest
import com.carbookr.ordermanagement.shared.ValidationMessages
import jakarta.validation.Constraint
import jakarta.validation.ConstraintValidator
import jakarta.validation.ConstraintValidatorContext
import jakarta.validation.Payload
import kotlin.reflect.KClass

/** A product appears at most once in an order: duplicates are refused, never merged. */
@Target(AnnotationTarget.FIELD)
@Retention(AnnotationRetention.RUNTIME)
@Constraint(validatedBy = [UniqueProductIdsValidator::class])
annotation class UniqueProductIds(
    val message: String = ValidationMessages.DUPLICATE_PRODUCT_ID,
    val groups: Array<KClass<*>> = [],
    val payload: Array<KClass<out Payload>> = [],
)

class UniqueProductIdsValidator : ConstraintValidator<UniqueProductIds, List<CreateOrderLineRequest>?> {

    override fun isValid(lines: List<CreateOrderLineRequest>?, context: ConstraintValidatorContext): Boolean {
        val duplicates = lines.orEmpty().mapNotNull { it.productId }.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
        if (duplicates.isEmpty()) return true

        // Only digits are interpolated in the template: no expression language injection is possible.
        context.disableDefaultConstraintViolation()
        context.buildConstraintViolationWithTemplate(
            "${ValidationMessages.DUPLICATE_PRODUCT_ID} (duplicates: ${duplicates.joinToString()})",
        )
            .addConstraintViolation()
        return false
    }
}
