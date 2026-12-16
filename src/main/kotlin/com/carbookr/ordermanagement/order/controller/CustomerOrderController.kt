package com.carbookr.ordermanagement.order.controller

import com.carbookr.ordermanagement.order.dto.CustomerOrdersQuery
import com.carbookr.ordermanagement.order.dto.OrderPageResponse
import com.carbookr.ordermanagement.order.service.OrderService
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.media.Schema
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

/** Orders seen from their customer: served by the order module, the customer module knows nothing about orders. */
@RestController
class CustomerOrderController(private val orderService: OrderService) {

    /** Inputs are read as text from their only source (path, query string), then checked together by [CustomerOrdersQuery.parse]. */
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
