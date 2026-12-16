package com.carbookr.ordermanagement.shared.exception

import com.carbookr.ordermanagement.shared.BusinessException
import org.springframework.beans.TypeMismatchException
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.HttpStatusCode
import org.springframework.http.ProblemDetail
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.orm.ObjectOptimisticLockingFailureException
import org.springframework.validation.BindException
import org.springframework.validation.FieldError as SpringFieldError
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

    /** One invalid field of the request. */
    data class FieldError(val field: String, val message: String)

    @ExceptionHandler(BusinessException::class)
    fun handleBusinessException(exception: BusinessException): ResponseEntity<ProblemDetail> {
        val problem = ProblemDetail.forStatusAndDetail(exception.status, exception.message)
        problem.setProperty(CODE, exception.code)
        exception.properties.forEach(problem::setProperty)
        return ResponseEntity.status(exception.status).body(problem)
    }

    /**
     * `@Version` conflict detected at commit: another request modified the same row meanwhile (A13, C18).
     * Safety net only (C20-W4): confirmation, cancellation and the expiry job lock the order when they read it, so no
     * known path produces this conflict any more.
     * The message says "the order" because Order is the only versioned entity today: adapt it if another gets `@Version`.
     */
    @ExceptionHandler(ObjectOptimisticLockingFailureException::class)
    fun handleOptimisticLockingFailure(exception: ObjectOptimisticLockingFailureException): ResponseEntity<ProblemDetail> {
        logger.warn("Concurrent modification of ${exception.persistentClassName} ${exception.identifier}")
        val problem = ProblemDetail.forStatusAndDetail(
            HttpStatus.CONFLICT,
            "The order was modified by another request at the same time: reload it and try again.",
        )
        problem.setProperty(CODE, "CONCURRENT_MODIFICATION")
        return ResponseEntity.status(HttpStatus.CONFLICT).body(problem)
    }

    override fun handleMethodArgumentNotValid(
        ex: MethodArgumentNotValidException,
        headers: HttpHeaders,
        status: HttpStatusCode,
        request: WebRequest,
    ): ResponseEntity<Any> = handleBindException(ex)

    /** Inputs bound and validated by a controller itself, e.g. `GET /customers/{id}/orders` (C14). */
    @ExceptionHandler(BindException::class)
    fun handleBindException(ex: BindException): ResponseEntity<Any> {
        val errors = ex.bindingResult.fieldErrors
            .map { FieldError(it.field, fieldErrorMessage(it)) }
            .sortedWith(compareBy(FieldError::field, FieldError::message))
        return validationError(errors)
    }

    /** A value that could not be converted (e.g. `?page=abc`) gets a fixed message: the default one is technical. */
    private fun fieldErrorMessage(error: SpringFieldError): String =
        if (error.isBindingFailure && error.contains(TypeMismatchException::class.java)) {
            invalidValueMessage(error.unwrap(TypeMismatchException::class.java).requiredType)
        } else {
            error.defaultMessage ?: "is invalid"
        }

    /** Constraint violated by a URL parameter, e.g. `GET /orders/0` (C13). */
    override fun handleHandlerMethodValidationException(
        ex: HandlerMethodValidationException,
        headers: HttpHeaders,
        status: HttpStatusCode,
        request: WebRequest,
    ): ResponseEntity<Any> {
        val errors = ex.parameterValidationResults
            .flatMap { result ->
                val field = result.methodParameter.parameterName ?: "value"
                result.resolvableErrors.map { FieldError(field, it.defaultMessage ?: "is invalid") }
            }
            .sortedWith(compareBy(FieldError::field, FieldError::message))
        return validationError(errors)
    }

    /** URL parameter that cannot be converted, e.g. `GET /orders/abc` or an id beyond BIGINT (C13). */
    override fun handleTypeMismatch(
        ex: TypeMismatchException,
        headers: HttpHeaders,
        status: HttpStatusCode,
        request: WebRequest,
    ): ResponseEntity<Any> =
        validationError(listOf(FieldError(ex.propertyName ?: "value", invalidValueMessage(ex.requiredType))))

    /** Unexpected error: logged with its stack trace, answered without any technical detail (C12). */
    @ExceptionHandler(Exception::class)
    fun handleUnexpectedException(exception: Exception): ResponseEntity<ProblemDetail> {
        logger.error("Unexpected error", exception)
        val problem = ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected error occurred")
        problem.setProperty(CODE, "INTERNAL_ERROR")
        return ResponseEntity.internalServerError().body(problem)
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

    private fun codeOf(statusCode: HttpStatusCode): String = when {
        statusCode.value() == HttpStatus.BAD_REQUEST.value() -> "VALIDATION_ERROR"
        else -> HttpStatus.resolve(statusCode.value())?.name ?: "HTTP_${statusCode.value()}"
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
            listOf(FieldError(fieldPath(cause.path), invalidValueMessage(cause.targetType)))
        } else {
            emptyList()
        }
        return validationError(errors, fallbackDetail = "Malformed JSON request")
    }

    private fun validationError(errors: List<FieldError>, fallbackDetail: String = "Invalid request"): ResponseEntity<Any> {
        val detail = if (errors.isEmpty()) {
            fallbackDetail
        } else {
            "Invalid request: " + errors.joinToString("; ") { "${it.field} ${it.message}" }
        }
        val problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, detail)
        problem.setProperty(CODE, "VALIDATION_ERROR")
        problem.setProperty("errors", errors)
        return ResponseEntity.badRequest().body(problem)
    }

    private fun fieldPath(path: List<JacksonException.Reference>): String =
        path.joinToString("") { reference ->
            reference.propertyName?.let { ".$it" } ?: "[${reference.index}]"
        }.removePrefix(".")

    private fun invalidValueMessage(targetType: Class<*>?): String = when {
        targetType == null -> "has an invalid value"
        targetType.isEnum -> "must be one of ${targetType.enumConstants.joinToString(", ", "[", "]")}"
        targetType in INTEGER_TYPES -> "must be an integer"
        else -> "has an invalid value"
    }

    private companion object {
        const val CODE = "code"

        val INTEGER_TYPES: Set<Class<*>> = setOf(
            Int::class.java,
            Int::class.javaObjectType,
            Long::class.java,
            Long::class.javaObjectType,
        )
    }
}
