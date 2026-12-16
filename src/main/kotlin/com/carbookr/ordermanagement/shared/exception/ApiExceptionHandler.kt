package com.carbookr.ordermanagement.shared.exception

import com.carbookr.ordermanagement.shared.BusinessException
import com.carbookr.ordermanagement.shared.ValidationException
import com.carbookr.ordermanagement.shared.ValidationMessages
import org.springframework.beans.TypeMismatchException
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.HttpStatusCode
import org.springframework.http.ProblemDetail
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.orm.ObjectOptimisticLockingFailureException
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.context.request.WebRequest
import org.springframework.web.method.annotation.HandlerMethodValidationException
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler
import tools.jackson.core.JacksonException
import tools.jackson.databind.exc.MismatchedInputException

/** Renders errors as `ProblemDetail` with a `code` property, without any technical detail (C11). */
@RestControllerAdvice
class ApiExceptionHandler : ResponseEntityExceptionHandler() {

    /** One invalid field of the request, rendered as `{"field": ..., "message": ...}`. */
    data class InvalidField(val field: String, val message: String)

    /** The HTTP status of a business error comes from its code, see [BUSINESS_STATUSES]. */
    @ExceptionHandler(BusinessException::class)
    fun handleBusinessException(exception: BusinessException): ResponseEntity<Any> =
        problem(BUSINESS_STATUSES.getValue(exception.code), exception.code, exception.message, exception.properties)

    /**
     * `@Version` conflict (A13, C18). Safety net: confirmation, cancellation and the expiry job lock the order (C20),
     * so no known path produces this conflict. Says "the order": Order is the only versioned entity.
     */
    @ExceptionHandler(ObjectOptimisticLockingFailureException::class)
    fun handleOptimisticLockingFailure(exception: ObjectOptimisticLockingFailureException): ResponseEntity<Any> {
        logger.warn("Concurrent modification of ${exception.persistentClassName} ${exception.identifier}")
        return problem(
            HttpStatus.CONFLICT,
            "CONCURRENT_MODIFICATION",
            "The order was modified by another request at the same time: reload it and try again.",
        )
    }

    override fun handleMethodArgumentNotValid(
        ex: MethodArgumentNotValidException,
        headers: HttpHeaders,
        status: HttpStatusCode,
        request: WebRequest,
    ): ResponseEntity<Any> =
        validationError(ex.bindingResult.fieldErrors.map { InvalidField(it.field, it.defaultMessage ?: ValidationMessages.IS_INVALID) })

    /** Inputs checked by a controller itself, e.g. `GET /customers/{id}/orders` (C14). */
    @ExceptionHandler(ValidationException::class)
    fun handleValidationException(ex: ValidationException): ResponseEntity<Any> =
        validationError(ex.errors.map { (field, message) -> InvalidField(field, message) })

    /** Constraint violated by a URL parameter, e.g. `GET /orders/0` (C13). */
    override fun handleHandlerMethodValidationException(
        ex: HandlerMethodValidationException,
        headers: HttpHeaders,
        status: HttpStatusCode,
        request: WebRequest,
    ): ResponseEntity<Any> =
        validationError(
            ex.parameterValidationResults.flatMap { result ->
                val field = result.methodParameter.parameterName ?: "value"
                result.resolvableErrors.map { InvalidField(field, it.defaultMessage ?: ValidationMessages.IS_INVALID) }
            },
        )

    /** URL parameter that cannot be converted, e.g. `GET /orders/abc` or an id beyond BIGINT (C13). */
    override fun handleTypeMismatch(
        ex: TypeMismatchException,
        headers: HttpHeaders,
        status: HttpStatusCode,
        request: WebRequest,
    ): ResponseEntity<Any> =
        validationError(listOf(InvalidField(ex.propertyName ?: "value", invalidValueMessage(ex.requiredType))))

    /** Unexpected error: logged with its stack trace, answered without any technical detail (C12). */
    @ExceptionHandler(Exception::class)
    fun handleUnexpectedException(exception: Exception): ResponseEntity<Any> {
        logger.error("Unexpected error", exception)
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "An unexpected error occurred")
    }

    /**
     * Every other Spring MVC error (405, 415, argument type mismatch...) gets a `code` too (C12):
     * VALIDATION_ERROR for a 400, otherwise the name of the HTTP status (e.g. METHOD_NOT_ALLOWED).
     */
    override fun createResponseEntity(
        body: Any?,
        headers: HttpHeaders,
        statusCode: HttpStatusCode,
        request: WebRequest,
    ): ResponseEntity<Any> {
        if (body is ProblemDetail && body.properties?.containsKey(CODE) != true) {
            body.setProperty(CODE, codeOf(statusCode))
        }
        return super.createResponseEntity(body, headers, statusCode, request)
    }

    private fun codeOf(statusCode: HttpStatusCode): String =
        if (statusCode.value() == HttpStatus.BAD_REQUEST.value()) {
            "VALIDATION_ERROR"
        } else {
            HttpStatus.resolve(statusCode.value())?.name ?: "HTTP_${statusCode.value()}"
        }

    /** Malformed JSON or a value of the wrong type: the field is located from the parsing path, never echoed raw. */
    override fun handleHttpMessageNotReadable(
        ex: HttpMessageNotReadableException,
        headers: HttpHeaders,
        status: HttpStatusCode,
        request: WebRequest,
    ): ResponseEntity<Any> {
        val cause = ex.cause
        val errors = if (cause is MismatchedInputException && cause.path.isNotEmpty()) {
            listOf(InvalidField(fieldPath(cause.path), invalidValueMessage(cause.targetType)))
        } else {
            emptyList()
        }
        return validationError(errors, fallbackDetail = "Malformed JSON request")
    }

    /** 400 listing the invalid fields, sorted so that the response does not depend on the validation order. */
    private fun validationError(errors: List<InvalidField>, fallbackDetail: String = ValidationMessages.INVALID_REQUEST): ResponseEntity<Any> {
        val sorted = errors.sortedWith(compareBy(InvalidField::field, InvalidField::message))
        val detail = if (sorted.isEmpty()) {
            fallbackDetail
        } else {
            "${ValidationMessages.INVALID_REQUEST}: " + sorted.joinToString("; ") { "${it.field} ${it.message}" }
        }
        return problem(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", detail, mapOf("errors" to sorted))
    }

    private fun problem(
        status: HttpStatusCode,
        code: String,
        detail: String?,
        properties: Map<String, Any> = emptyMap(),
    ): ResponseEntity<Any> {
        val problem = ProblemDetail.forStatusAndDetail(status, detail)
        problem.setProperty(CODE, code)
        properties.forEach(problem::setProperty)
        return ResponseEntity.status(status).body(problem)
    }

    private fun fieldPath(path: List<JacksonException.Reference>): String =
        path.joinToString("") { reference ->
            reference.propertyName?.let { ".$it" } ?: "[${reference.index}]"
        }.removePrefix(".")

    private fun invalidValueMessage(targetType: Class<*>?): String = when {
        targetType?.isEnum == true -> "must be one of ${targetType.enumConstants.joinToString(", ", "[", "]")}"
        targetType in INTEGER_TYPES -> ValidationMessages.MUST_BE_INTEGER
        else -> ValidationMessages.INVALID_VALUE
    }

    internal companion object {
        private const val CODE = "code"

        /**
         * HTTP status of every business error code, in one place: the domain does not know the web.
         * No default status: `BusinessStatusesTest` checks that every business exception has an entry.
         */
        val BUSINESS_STATUSES: Map<String, HttpStatus> = mapOf(
            "ORDER_NOT_FOUND" to HttpStatus.NOT_FOUND,
            "CUSTOMER_NOT_FOUND" to HttpStatus.NOT_FOUND,
            "UNKNOWN_CUSTOMER" to HttpStatus.UNPROCESSABLE_CONTENT,
            "UNKNOWN_PRODUCT" to HttpStatus.UNPROCESSABLE_CONTENT,
            "INSUFFICIENT_STOCK" to HttpStatus.CONFLICT,
            "RESERVATION_EXPIRED" to HttpStatus.CONFLICT,
            "CANCELLATION_WINDOW_EXPIRED" to HttpStatus.CONFLICT,
            "INVALID_ORDER_STATUS" to HttpStatus.CONFLICT,
        )

        private val INTEGER_TYPES: Set<Class<*>> = setOf(
            Int::class.java,
            Int::class.javaObjectType,
            Long::class.java,
            Long::class.javaObjectType,
        )
    }
}
