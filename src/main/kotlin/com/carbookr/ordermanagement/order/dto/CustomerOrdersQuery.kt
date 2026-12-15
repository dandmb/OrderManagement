package com.carbookr.ordermanagement.order.dto

import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.Positive

/**
 * Inputs of `GET /customers/{id}/orders` (C14): the customer id of the URL and the page parameters.
 * Bound and validated as one object so that every invalid input is reported at once, whether out of bounds
 * or not a number (Q7). An empty or absent `page` / `size` takes its default value.
 * A value that cannot be converted is passed as null and already reported as a binding error: the object still
 * exists so that the other inputs are validated, and its fallback values are never used (the request is rejected).
 * Messages are explicit: the default ones follow the request locale, error messages must stay in English (C11).
 */
class CustomerOrdersQuery(id: Long?, page: Int?, size: Int?) {

    @field:Positive(message = "must be greater than 0")
    val id: Long = id ?: UNCONVERTED_ID

    @field:Min(0, message = "must be greater than or equal to 0")
    val page: Int = page ?: DEFAULT_PAGE

    @field:Min(MIN_SIZE, message = SIZE_MESSAGE)
    @field:Max(MAX_SIZE, message = SIZE_MESSAGE)
    val size: Int = size ?: DEFAULT_SIZE

    private companion object {
        const val UNCONVERTED_ID = 0L
        const val DEFAULT_PAGE = 0
        const val DEFAULT_SIZE = 20
        const val MIN_SIZE = 1L
        const val MAX_SIZE = 100L
        const val SIZE_MESSAGE = "must be between $MIN_SIZE and $MAX_SIZE"
    }
}
