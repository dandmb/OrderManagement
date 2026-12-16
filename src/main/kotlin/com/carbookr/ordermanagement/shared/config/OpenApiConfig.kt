package com.carbookr.ordermanagement.shared.config

import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.info.Info
import io.swagger.v3.oas.models.media.ArraySchema
import io.swagger.v3.oas.models.media.Content
import io.swagger.v3.oas.models.media.IntegerSchema
import io.swagger.v3.oas.models.media.MediaType
import io.swagger.v3.oas.models.media.ObjectSchema
import io.swagger.v3.oas.models.media.Schema
import io.swagger.v3.oas.models.media.StringSchema
import org.springdoc.core.customizers.OpenApiCustomizer
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

/**
 * OpenAPI contract (`/v3/api-docs`, disabled in prod): the API description and the `Problem` schema of every error.
 * Controllers only declare their error codes with `@ApiResponse(responseCode, description)`: every 4xx response
 * gets the `application/problem+json` body declared here once (instead of the return type springdoc infers).
 */
@Configuration(proxyBeanMethods = false)
class OpenApiConfig {

    @Bean
    fun problemDetailOpenApiCustomizer(): OpenApiCustomizer = OpenApiCustomizer { openApi ->
        openApi.info(
            Info()
                .title("Carbookr order management API")
                .version("1.0")
                .description(
                    "Orders with stock reservation, pricing (quantity and loyalty discounts, shipping fees), " +
                        "confirmation within 15 minutes and cancellation within 24 hours. " +
                        "Every error is a ProblemDetail (RFC 9457) carrying a stable `code`.",
                ),
        )
        openApi.schema(PROBLEM, problemSchema())
        addProblemBodyToErrors(openApi)
    }

    private fun addProblemBodyToErrors(openApi: OpenAPI) {
        val problemBody = Content().addMediaType(
            PROBLEM_JSON,
            MediaType().schema(Schema<Any>().`$ref`("#/components/schemas/$PROBLEM")),
        )
        openApi.paths.orEmpty().values
            .flatMap { it.readOperations() }
            .flatMap { it.responses.orEmpty().entries }
            .filter { (code, _) -> code.startsWith("4") }
            .forEach { (_, response) -> response.content = problemBody }
    }

    private fun problemSchema(): Schema<*> =
        ObjectSchema()
            .description("Error response (RFC 9457 ProblemDetail) with a stable `code`; extra properties depend on the code.")
            .addProperty("type", StringSchema().format("uri").example("about:blank"))
            .addProperty("title", StringSchema().example("Conflict"))
            .addProperty("status", IntegerSchema().example(409))
            .addProperty("detail", StringSchema().example("Order 42 is CANCELLED: only a PENDING order can be confirmed."))
            .addProperty("instance", StringSchema().format("uri").example("/orders/42/confirm"))
            .addProperty("code", StringSchema().description("Stable error code, see each response").example("INVALID_ORDER_STATUS"))
            .addProperty(
                "errors",
                ArraySchema()
                    .description("VALIDATION_ERROR only: every invalid field, sorted by field")
                    .items(
                        ObjectSchema()
                            .addProperty("field", StringSchema().example("lines[0].quantity"))
                            .addProperty("message", StringSchema().example("must be greater than 0")),
                    ),
            )
            .addProperty("orderId", IntegerSchema().format("int64").description("Order concerned by the error, when there is one"))
            .addProperty("customerId", IntegerSchema().format("int64").description("CUSTOMER_NOT_FOUND, UNKNOWN_CUSTOMER"))
            .addProperty("productId", IntegerSchema().format("int64").description("UNKNOWN_PRODUCT, INSUFFICIENT_STOCK"))
            .addProperty("currentStatus", StringSchema().description("INVALID_ORDER_STATUS: current status of the order"))
            .addProperty("requestedQuantity", IntegerSchema().description("INSUFFICIENT_STOCK"))
            .addProperty("availableQuantity", IntegerSchema().description("INSUFFICIENT_STOCK"))
            .required(listOf("title", "status", "detail", "code")) as Schema<*>

    private companion object {
        const val PROBLEM = "Problem"
        const val PROBLEM_JSON = "application/problem+json"
    }
}
