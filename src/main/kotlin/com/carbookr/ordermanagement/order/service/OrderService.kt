package com.carbookr.ordermanagement.order.service

import com.carbookr.ordermanagement.catalog.StockService
import com.carbookr.ordermanagement.customer.CustomerService
import com.carbookr.ordermanagement.order.dto.CreateOrderRequest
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

    /** Creates a PENDING order and reserves its stock in one transaction: any refusal leaves no order and no reservation. */
    @Transactional
    fun createOrder(request: CreateOrderRequest): OrderResponse {
        // Validated by Bean Validation (C11): no field can be null here.
        val customerId = checkNotNull(request.customerId)
        val shippingZone = checkNotNull(request.shippingZone)
        val quantities = checkNotNull(request.lines)
            .associate { checkNotNull(it.productId) to checkNotNull(it.quantity) }
        val customerStatus = customerService.findStatus(customerId) ?: throw UnknownCustomerException(customerId)
        val products = stockService.findProducts(quantities.keys).associateBy { it.id }
        (quantities.keys - products.keys).minOrNull()?.let { throw UnknownProductException(it) }

        val order = Order.create(
            customerId = customerId,
            customerStatus = customerStatus,
            shippingZone = shippingZone,
            lines = quantities.map { (productId, quantity) ->
                val product = products.getValue(productId)
                OrderLine(productId, quantity, product.unitPrice, product.unitWeightKg)
            },
            now = Instant.now(clock),
        )
        stockService.reserve(order.lines.associate { it.productId to it.quantity })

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
        if (customerService.findStatus(customerId) == null) throw CustomerNotFoundException(customerId)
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
     * The order is locked by its read (C18, C20): a concurrent cancellation, confirmation or expiry waits, then reads
     * the new state and gets the exact refusal, so the stock is given back once. A refusal is thrown by [Order.cancel]
     * before any change, so nothing is written. The lines are loaded lazily afterwards: 3 + n statements (C20-W1).
     */
    @Transactional
    fun cancelOrder(orderId: Long): OrderResponse {
        val order = orderRepository.findForUpdateById(orderId) ?: throw OrderNotFoundException(orderId)
        order.cancel(Instant.now(clock))
        stockService.release(order.lines.associate { it.productId to it.quantity })
        return OrderResponse.from(order)
    }
}
