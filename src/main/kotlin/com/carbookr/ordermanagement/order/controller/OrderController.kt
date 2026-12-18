package com.carbookr.ordermanagement.order.controller

import com.carbookr.ordermanagement.order.dto.request.CreateOrderRequest
import com.carbookr.ordermanagement.order.dto.response.OrderResponse
import com.carbookr.ordermanagement.order.service.OrderService
import com.carbookr.ordermanagement.order.util.parsePathId
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.headers.Header
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.responses.ApiResponse
import jakarta.validation.Valid
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.servlet.support.ServletUriComponentsBuilder

/** The `id` of the URL is read as text, then strictly by [parsePathId], as for the list of a customer. */
@RestController
@RequestMapping("/orders")
class OrderController(private val orderService: OrderService) {

    @Operation(summary = "Create an order and reserve its stock for 15 minutes")
    @ApiResponse(
        responseCode = "201",
        description = "Order created (PENDING)",
        headers = [Header(name = "Location", description = "URL of the created order", schema = Schema(type = "string", format = "uri"))],
        content = [Content(mediaType = "application/json", schema = Schema(implementation = OrderResponse::class))],
    )
    @ApiResponse(responseCode = "400", description = "VALIDATION_ERROR: invalid request, every invalid field listed in `errors`")
    @ApiResponse(responseCode = "409", description = "INSUFFICIENT_STOCK: a line exceeds the stock, the whole order is refused")
    @ApiResponse(responseCode = "422", description = "UNKNOWN_CUSTOMER or UNKNOWN_PRODUCT: unknown reference in the request body")
    @PostMapping
    fun createOrder(
        @Valid @RequestBody request: CreateOrderRequest,
    ): ResponseEntity<OrderResponse> {
        val order = orderService.createOrder(request)
        val location = ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}").buildAndExpand(order.id).toUri()
        return ResponseEntity.created(location).body(order)
    }

    @Operation(summary = "Get an order")
    @ApiResponse(responseCode = "200", description = "The order")
    @ApiResponse(responseCode = "400", description = INVALID_ID)
    @ApiResponse(responseCode = "404", description = ORDER_NOT_FOUND)
    @GetMapping("/{id}")
    fun getOrder(
        @Parameter(description = ORDER_ID, schema = Schema(type = "integer", format = "int64")) @PathVariable id: String,
    ): OrderResponse = orderService.getOrder(parsePathId(id))

    /** No request body: any body or content type sent is ignored. */
    @Operation(summary = "Confirm a PENDING order within 15 minutes of its creation")
    @ApiResponse(responseCode = "200", description = "The confirmed order")
    @ApiResponse(responseCode = "400", description = INVALID_ID)
    @ApiResponse(responseCode = "404", description = ORDER_NOT_FOUND)
    @ApiResponse(
        responseCode = "409",
        description = "INVALID_ORDER_STATUS: the order is not PENDING (`currentStatus`); RESERVATION_EXPIRED: 15 minutes are over",
    )
    @PostMapping("/{id}/confirm")
    fun confirmOrder(
        @Parameter(description = ORDER_ID, schema = Schema(type = "integer", format = "int64")) @PathVariable id: String,
    ): OrderResponse = orderService.confirmOrder(parsePathId(id))

    /** No request body: any body or content type sent is ignored, as for the confirmation. */
    @Operation(summary = "Cancel an order within 24 hours of its creation and release its stock")
    @ApiResponse(responseCode = "200", description = "The cancelled order")
    @ApiResponse(responseCode = "400", description = INVALID_ID)
    @ApiResponse(responseCode = "404", description = ORDER_NOT_FOUND)
    @ApiResponse(
        responseCode = "409",
        description = "INVALID_ORDER_STATUS: the order is already CANCELLED (`currentStatus`); " +
            "CANCELLATION_WINDOW_EXPIRED: 24 hours are over",
    )
    @PostMapping("/{id}/cancel")
    fun cancelOrder(
        @Parameter(description = ORDER_ID, schema = Schema(type = "integer", format = "int64")) @PathVariable id: String,
    ): OrderResponse = orderService.cancelOrder(parsePathId(id))

    private companion object {
        const val ORDER_ID = "Order id"
        const val INVALID_ID = "VALIDATION_ERROR: the id is not a positive integer"
        const val ORDER_NOT_FOUND = "ORDER_NOT_FOUND: no order has this id"
    }
}
