package com.carbookr.ordermanagement.shared

/** Validation messages of the API, kept in English whatever the locale (C11); `const` so that annotations can use them. */
object ValidationMessages {
    /** Prefix of the `detail` of a 400 `VALIDATION_ERROR`. */
    const val INVALID_REQUEST = "Invalid request"

    /** Mandatory value missing. */
    const val REQUIRED = "is required"

    /** Value that must be strictly positive (ids, quantities). */
    const val MUST_BE_POSITIVE = "must be greater than 0"

    /** Value that must be positive or zero (page number). */
    const val MUST_NOT_BE_NEGATIVE = "must be greater than or equal to 0"

    /** Page size out of its allowed range. */
    const val PAGE_SIZE_OUT_OF_RANGE = "must be between 1 and 100"

    /** Value that cannot be read as an integer. */
    const val MUST_BE_INTEGER = "must be an integer"

    /** Value of a type other than integer or enum that cannot be read. */
    const val INVALID_VALUE = "has an invalid value"

    /** Fallback when a constraint violation carries no message. */
    const val IS_INVALID = "is invalid"

    /** Order without any line. */
    const val AT_LEAST_ONE_LINE = "must contain at least one line"

    /** Same product on two lines of an order (A11); the duplicates may be appended. */
    const val DUPLICATE_PRODUCT_ID = "must not contain the same productId twice"
}
