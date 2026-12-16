package com.carbookr.ordermanagement.shared

/** Business error rendered as a `ProblemDetail` carrying [code] and [properties] (C11); public API of `shared`. */
abstract class BusinessException(
    val code: String,
    message: String,
    val properties: Map<String, Any> = emptyMap(),
) : RuntimeException(message)
