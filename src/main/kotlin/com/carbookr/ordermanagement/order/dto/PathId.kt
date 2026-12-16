package com.carbookr.ordermanagement.order.dto

import com.carbookr.ordermanagement.shared.ValidationException
import com.carbookr.ordermanagement.shared.ValidationMessages

/*
 * Strict reading of an id of the URL (`/orders/{id}`, `/customers/{id}/orders`, C14): only plain decimal integers.
 * Spring's own conversion to `Long` would also accept hexadecimal (`0x1`, `#1`) and surrounding spaces.
 */

/** Why [rawId] is not a valid id of the URL, or `null` when it is one. */
fun pathIdError(rawId: String): String? {
    val id = rawId.toLongOrNull()
    return when {
        id == null -> ValidationMessages.MUST_BE_INTEGER
        id <= 0 -> ValidationMessages.MUST_BE_POSITIVE
        else -> null
    }
}

/** The id of the URL, or a 400 `VALIDATION_ERROR` on the field `id`. */
fun parsePathId(rawId: String): Long {
    pathIdError(rawId)?.let { throw ValidationException(mapOf("id" to it)) }
    return rawId.toLong()
}
