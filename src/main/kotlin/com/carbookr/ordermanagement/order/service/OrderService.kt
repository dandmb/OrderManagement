package com.carbookr.ordermanagement.order.service

import com.carbookr.ordermanagement.catalog.StockService
import com.carbookr.ordermanagement.customer.CustomerService
import com.carbookr.ordermanagement.order.dto.OrderPageResponse
import com.carbookr.ordermanagement.order.dto.OrderResponse
import com.carbookr.ordermanagement.order.entity.Order
import com.carbookr.ordermanagement.order.entity.OrderLine
import com.carbookr.ordermanagement.order.exception.CustomerNotFoundException
import com.carbookr.ordermanagement.order.exception.OrderNotFoundException
import com.carbookr.ordermanagement.order.exception.UnknownCustomerException
import com.carbookr.ordermanagement.order.exception.UnknownProductException
import com.carbookr.ordermanagement.order.repository.OrderRepository
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Isolation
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

    /**
     * One page of the customer's orders, most recent first, as stored at creation (A12, C14).
     * Paginated in the database without fetching collections, then the page is loaded with its lines in one query:
     * the number of SQL statements does not depend on the page size nor on the number of lines.
     */
    // Count and page must read the same PostgreSQL snapshot: READ COMMITTED takes one per statement.
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    fun listCustomerOrders(customerId: Long, page: Int, size: Int): OrderPageResponse {
        if (customerService.findCustomer(customerId) == null) throw CustomerNotFoundException(customerId)
        val totalElements = orderRepository.countByCustomerId(customerId)
        val pageRequest = PageRequest.of(page, size)
        val content = if (pageRequest.offset >= totalElements) {
            emptyList()
        } else {
            val ids = orderRepository.findPageIdsByCustomerId(customerId, pageRequest)
            val orders = orderRepository.findAllWithLinesByIdIn(ids).associateBy { it.id }
            ids.map { orders.getValue(it) }.map(OrderResponse::from)
        }
        return OrderPageResponse.of(content, page, size, totalElements)
    }

    /**
     * Confirms a PENDING order within its 15 minutes (C15, C15b). The order is locked by its read (C18, C19): a
     * concurrent confirmation, cancellation or expiry waits, then reads the new state and gets the exact refusal.
     * A refusal is thrown by [Order.confirm] before any change, so nothing is written. The lines are loaded lazily
     * by [OrderResponse.from]: 3 statements for a successful confirmation (C19-V1).
     */
    @Transactional
    fun confirmOrder(orderId: Long): OrderResponse {
        val order = orderRepository.findForUpdateById(orderId) ?: throw OrderNotFoundException(orderId)
        order.confirm(Instant.now(clock))
        return OrderResponse.from(order)
    }

    /**
     * Cancels a PENDING or CONFIRMED order within 24 hours and gives its stock back in the same transaction (C16).
     * A refusal is thrown by [Order.cancel] before any change, so nothing is written; a concurrent modification fails
     * the versioned update of the order, flushed before the release, so the stock is never touched (L7).
     */
    @Transactional
    fun cancelOrder(orderId: Long): OrderResponse {
        val order = orderRepository.findWithLinesById(orderId) ?: throw OrderNotFoundException(orderId)
        order.cancel(Instant.now(clock))
        // Lock the order before the products (L7): a version conflict fails here, before the stock is touched.
        orderRepository.flush()
        stockService.release(order.lines.associate { it.productId to it.quantity })
        return OrderResponse.from(order)
    }
}
