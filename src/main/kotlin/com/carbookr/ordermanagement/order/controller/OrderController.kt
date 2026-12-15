package com.carbookr.ordermanagement.order.controller

import com.carbookr.ordermanagement.order.dto.CreateOrderRequest
import com.carbookr.ordermanagement.order.dto.OrderResponse
import com.carbookr.ordermanagement.order.service.OrderService
import jakarta.validation.Valid
import org.springframework.http.ResponseEntity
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
        val order = orderService.createOrder(request.toNewOrder())
        val location = ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}").buildAndExpand(order.id).toUri()
        return ResponseEntity.created(location).body(order)
    }
}
