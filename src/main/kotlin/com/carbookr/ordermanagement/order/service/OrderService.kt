package com.carbookr.ordermanagement.order.service

import com.carbookr.ordermanagement.catalog.StockService
import com.carbookr.ordermanagement.customer.CustomerService
import com.carbookr.ordermanagement.order.dto.OrderResponse
import com.carbookr.ordermanagement.order.entity.Order
import com.carbookr.ordermanagement.order.entity.OrderLine
import com.carbookr.ordermanagement.order.exception.OrderNotFoundException
import com.carbookr.ordermanagement.order.exception.UnknownCustomerException
import com.carbookr.ordermanagement.order.exception.UnknownProductException
import com.carbookr.ordermanagement.order.repository.OrderRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.Instant

@Service
class OrderService(
    private val customerService: CustomerService,
    private val stockService: StockService,
    private val orderRepository: OrderRepository,
    private val clock: Clock,
) {

    /**
     * Creates a PENDING order and reserves its stock, all in one transaction (C6): any failure leaves no trace.
     * Checks follow the error priority of C11: unknown customer, then unknown product (422), then stock (409).
     */
    @Transactional
    fun createOrder(newOrder: NewOrder): OrderResponse {
        val customer = customerService.findCustomer(newOrder.customerId)
            ?: throw UnknownCustomerException(newOrder.customerId)
        val productIds = newOrder.lines.map { it.productId }
        val products = stockService.findProducts(productIds).associateBy { it.id }
        productIds.sorted().firstOrNull { it !in products }?.let { throw UnknownProductException(it) }

        val order = Order.create(
            customerId = customer.id,
            customerStatus = customer.status,
            shippingZone = newOrder.shippingZone,
            lines = newOrder.lines.map {
                val product = products.getValue(it.productId)
                OrderLine(it.productId, it.quantity, product.unitPrice, product.unitWeightKg)
            },
            now = Instant.now(clock),
        )
        order.lines.forEach { stockService.reserve(it.productId, it.quantity) }

        return OrderResponse.from(orderRepository.save(order))
    }

    /** Returns the order as stored at creation: nothing is recomputed (C3, C13). */
    @Transactional(readOnly = true)
    fun getOrder(orderId: Long): OrderResponse {
        val order = orderRepository.findWithLinesById(orderId) ?: throw OrderNotFoundException(orderId)
        return OrderResponse.from(order)
    }
}
