package com.carbookr.ordermanagement.order.controller

import com.carbookr.ordermanagement.order.dto.CreateOrderRequest
import com.carbookr.ordermanagement.order.dto.OrderResponse
import com.carbookr.ordermanagement.order.service.OrderService
import com.carbookr.ordermanagement.shared.ValidationMessages
import jakarta.validation.Valid
import jakarta.validation.constraints.Positive
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.servlet.support.ServletUriComponentsBuilder

@RestController
@RequestMapping("/orders")
class OrderController(private val orderService: OrderService) {

    @PostMapping
    fun createOrder(@Valid @RequestBody request: CreateOrderRequest): ResponseEntity<OrderResponse> {
        val order = orderService.createOrder(request)
        val location = ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}").buildAndExpand(order.id).toUri()
        return ResponseEntity.created(location).body(order)
    }

    @GetMapping("/{id}")
    fun getOrder(
        // Explicit message: the default one follows the request locale, error messages must stay in English (C11).
        @PathVariable @Positive(message = ValidationMessages.MUST_BE_POSITIVE) id: Long,
    ): OrderResponse = orderService.getOrder(id)

    /** No request body: any body or content type sent is ignored (Q14). */
    @PostMapping("/{id}/confirm")
    fun confirmOrder(
        @PathVariable @Positive(message = ValidationMessages.MUST_BE_POSITIVE) id: Long,
    ): OrderResponse = orderService.confirmOrder(id)

    /** No request body: any body or content type sent is ignored, as for the confirmation (Q14). */
    @PostMapping("/{id}/cancel")
    fun cancelOrder(
        @PathVariable @Positive(message = ValidationMessages.MUST_BE_POSITIVE) id: Long,
    ): OrderResponse = orderService.cancelOrder(id)
}
