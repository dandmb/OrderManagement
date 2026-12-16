package com.carbookr.ordermanagement.order.dto

import com.carbookr.ordermanagement.shared.ValidationException
import com.carbookr.ordermanagement.shared.ValidationMessages

/** Inputs of `GET /customers/{id}/orders` (C14): the customer id of the URL and the page parameters. */
data class CustomerOrdersQuery(val id: Long, val page: Int, val size: Int) {

    companion object {
        private const val DEFAULT_PAGE = 0
        private const val DEFAULT_SIZE = 20

        /**
         * Reads the raw inputs and reports every invalid one at once (Q7). An empty or absent `page` / `size` takes
         * its default value; only plain decimal integers are accepted. A repeated parameter reaches here joined
         * with a comma (`1,2`), so it is not an integer.
         */
        fun parse(id: String, page: String?, size: String?): CustomerOrdersQuery {
            val customerId = id.toLongOrNull()
            val pageNumber = if (page.isNullOrEmpty()) DEFAULT_PAGE else page.toIntOrNull()
            val pageSize = if (size.isNullOrEmpty()) DEFAULT_SIZE else size.toIntOrNull()
            val errors = listOfNotNull(
                errorOf("id", customerId, ValidationMessages.MUST_BE_POSITIVE) { it > 0 },
                errorOf("page", pageNumber, ValidationMessages.MUST_NOT_BE_NEGATIVE) { it >= 0 },
                errorOf("size", pageSize, ValidationMessages.PAGE_SIZE_OUT_OF_RANGE) { it in 1..100 },
            ).toMap()
            // A null value is already an error: tested again so that the compiler knows the values are set.
            if (errors.isNotEmpty() || customerId == null || pageNumber == null || pageSize == null) {
                throw ValidationException(errors)
            }
            return CustomerOrdersQuery(customerId, pageNumber, pageSize)
        }

        private fun <T : Any> errorOf(field: String, value: T?, message: String, isValid: (T) -> Boolean): Pair<String, String>? =
            when {
                value == null -> field to ValidationMessages.MUST_BE_INTEGER
                !isValid(value) -> field to message
                else -> null
            }
    }
}
