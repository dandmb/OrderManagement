package com.carbookr.ordermanagement.order.controller

import com.carbookr.ordermanagement.order.dto.request.CustomerOrdersQuery
import com.carbookr.ordermanagement.order.dto.response.OrderPageResponse
import com.carbookr.ordermanagement.order.service.OrderService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.responses.ApiResponse
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

/** Orders seen from their customer: served by the order module, the customer module knows nothing about orders. */
@RestController
class CustomerOrderController(private val orderService: OrderService) {

    /** Inputs are read as text from their only source (path, query string), then checked together by [CustomerOrdersQuery.parse]. */
    @Operation(summary = "List the orders of a customer, newest first, page by page")
    @ApiResponse(responseCode = "200", description = "A page of orders")
    @ApiResponse(responseCode = "400", description = "VALIDATION_ERROR: invalid id, page or size, every one listed in `errors`")
    @ApiResponse(responseCode = "404", description = "CUSTOMER_NOT_FOUND: no customer has this id")
    @GetMapping("/customers/{id}/orders")
    fun listCustomerOrders(
        @Parameter(description = "Customer id", schema = Schema(type = "integer", format = "int64"))
        @PathVariable id: String,
        @Parameter(description = "Page number, from 0", schema = Schema(type = "integer", format = "int32", example = "0"))
        @RequestParam(required = false) page: String?,
        @Parameter(description = "Page size, from 1 to 100", schema = Schema(type = "integer", format = "int32", example = "20"))
        @RequestParam(required = false) size: String?,
    ): OrderPageResponse {
        val query = CustomerOrdersQuery.parse(id, page, size)
        return orderService.listCustomerOrders(query.id, query.page, query.size)
    }
}
