package com.carbookr.ordermanagement.shared

import org.springframework.http.HttpStatus

/** Business error rendered as a `ProblemDetail` carrying [code] and [properties] (C11); public API of `shared`. */
abstract class BusinessException(
    val status: HttpStatus,
    val code: String,
    message: String,
    val properties: Map<String, Any> = emptyMap(),
) : RuntimeException(message)
