package com.carbookr.ordermanagement.shared

/** Inputs checked by hand, rendered as one 400 `VALIDATION_ERROR` listing every invalid field (C11); public API of `shared`. */
class ValidationException(val errors: Map<String, String>) : RuntimeException("${ValidationMessages.INVALID_REQUEST}: $errors")
