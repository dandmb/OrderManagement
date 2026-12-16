package com.carbookr.ordermanagement.order

import com.carbookr.ordermanagement.order.entity.OrderStatus
import com.carbookr.ordermanagement.order.repository.OrderRepository
import com.carbookr.ordermanagement.order.service.OrderService
import com.carbookr.ordermanagement.support.MutableClock
import com.carbookr.ordermanagement.support.MutableClockConfiguration
import com.carbookr.ordermanagement.support.TestData
import com.carbookr.ordermanagement.support.TestcontainersConfiguration
import com.jayway.jsonpath.JsonPath
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.RepeatedTest
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.http.MediaType
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * Concurrent confirmations: CA14 of CTT-10 and CA1, CA2 of CTT-18 (C18, C19), which replace CA13 and K7.
 * Interleavings are forced by an enclosing transaction holding the order's lock while the API runs on another
 * thread; every wait is bounded, so an interlock fails the test instead of hanging it.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration::class, MutableClockConfiguration::class)
class ConfirmOrderConcurrencyTest {

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Autowired
    private lateinit var clock: MutableClock

    @Autowired
    private lateinit var jdbc: JdbcClient

    @Autowired
    private lateinit var orderService: OrderService

    @Autowired
    private lateinit var orderRepository: OrderRepository

    @Autowired
    private lateinit var transactionTemplate: TransactionTemplate

    private lateinit var data: TestData

    private val executor = Executors.newSingleThreadExecutor()

    @BeforeEach
    fun setUp() {
        data = TestData(jdbc)
        clock.setTo(MutableClockConfiguration.DEFAULT_INSTANT)
    }

    @AfterEach
    fun tearDown() {
        executor.shutdownNow()
        data.deleteCreated()
        clock.setTo(MutableClockConfiguration.DEFAULT_INSTANT)
    }

    private data class Response(val status: Int, val body: String) {
        val code: String? get() = if (status == 200) null else JsonPath.read(body, "$.code")
    }

    private fun createOrder(customerId: Long, vararg lines: Pair<Long, Int>): Long {
        val body = """{"customerId":$customerId,"shippingZone":"FRANCE","lines":[${
            lines.joinToString(",") { (productId, quantity) -> """{"productId":$productId,"quantity":$quantity}""" }
        }]}"""
        val request = post("/orders").contentType(MediaType.APPLICATION_JSON).content(body)
        val response = mockMvc.perform(request).andReturn().response
        assertThat(response.status).isEqualTo(201)
        return JsonPath.read<Number>(response.contentAsString, "$.id").toLong()
    }

    /** Every confirmation waits on a common start latch, then all run at once, each on its own thread. */
    private fun confirmSimultaneously(orderIds: List<Long>): List<Response> {
        val executor = Executors.newFixedThreadPool(orderIds.size)
        try {
            val start = CountDownLatch(1)
            val futures = orderIds.map { orderId ->
                executor.submit<Response> {
                    start.await()
                    val response = mockMvc.perform(post("/orders/$orderId/confirm")).andReturn().response
                    Response(response.status, response.contentAsString)
                }
            }
            start.countDown()
            return futures.map { it.get(30, TimeUnit.SECONDS) }
        } finally {
            executor.shutdownNow()
        }
    }

    private data class StoredOrder(val status: Any?, val cancellationReason: Any?, val reservationExpiresAt: Any?)

    private fun storedOrder(orderId: Long): StoredOrder = data.orderRow(orderId).let {
        StoredOrder(it["status"], it["cancellation_reason"], it["reservation_expires_at"])
    }

    @RepeatedTest(5)
    fun `CA14 two simultaneous confirmations of an expired order are both refused and nothing is written`() {
        val customer = data.createCustomer("STANDARD")
        val product = data.createProduct("10.00", "0.100", stock = 10)
        val orderId = createOrder(customer, product to 3)
        val before = storedOrder(orderId)
        clock.setTo(Instant.parse("2026-12-15T10:20:00Z"))

        val responses = confirmSimultaneously(listOf(orderId, orderId))

        assertThat(responses.map { it.status }).containsExactly(409, 409)
        assertThat(responses.map { it.code }).containsExactly("RESERVATION_EXPIRED", "RESERVATION_EXPIRED")
        assertThat(before.status).isEqualTo("PENDING")
        assertThat(storedOrder(orderId)).isEqualTo(before)
        assertThat(data.stockOf(product)).isEqualTo(7)
    }

    /** A confirmation sent by the API on another thread, while the caller holds the order's lock. */
    private fun confirmOnAnotherThread(orderId: Long): Future<Response> = executor.submit<Response> {
        val response = mockMvc.perform(post("/orders/$orderId/confirm")).andReturn().response
        Response(response.status, response.contentAsString)
    }

    /** Observation wait of the test (not an application delay, C19-V2): the confirmation must not have ended. */
    private fun assertBlocked(confirmation: Future<Response>) {
        assertThatThrownBy { confirmation.get(OBSERVATION_MILLIS, TimeUnit.MILLISECONDS) }
            .isInstanceOf(TimeoutException::class.java)
    }

    private fun version(orderId: Long): Long = (data.orderRow(orderId)["version"] as Number).toLong()

    @Test
    fun `CTT-18 CA1 a confirmation waits for the one holding the order, then gets 409 INVALID_ORDER_STATUS`() {
        val customer = data.createCustomer("STANDARD")
        val product = data.createProduct("10.00", "0.100", stock = 10)
        val orderId = createOrder(customer, product to 2)
        val version = version(orderId)
        clock.setTo(Instant.parse("2026-12-15T10:05:00Z"))

        lateinit var second: Future<Response>
        val first = transactionTemplate.execute {
            val confirmed = orderService.confirmOrder(orderId)
            orderRepository.flush() // C1 has done all its work, it is only waiting for its commit
            second = confirmOnAnotherThread(orderId)
            assertBlocked(second)
            confirmed
        }
        val loser = second.get(10, TimeUnit.SECONDS)

        assertThat(first.status).isEqualTo(OrderStatus.CONFIRMED)
        assertThat(first.reservationExpiresAt).isNull()
        assertThat(loser.status).isEqualTo(409)
        assertThat(loser.code).isEqualTo("INVALID_ORDER_STATUS")
        assertThat(JsonPath.read<Number>(loser.body, "$.orderId").toLong()).isEqualTo(orderId)
        assertThat(JsonPath.read<String>(loser.body, "$.currentStatus")).isEqualTo("CONFIRMED")
        assertThat(JsonPath.read<String>(loser.body, "$.detail"))
            .isEqualTo("Order $orderId is CONFIRMED: only a PENDING order can be confirmed.")
        assertThat(storedOrder(orderId)).isEqualTo(StoredOrder("CONFIRMED", null, null))
        assertThat(version(orderId)).isEqualTo(version + 1)
        assertThat(data.stockOf(product)).isEqualTo(8)
    }

    @Test
    fun `CTT-18 CA2 a confirmation waits for a transaction holding the order, then sees its new state`() {
        val customer = data.createCustomer("STANDARD")
        val product = data.createProduct("10.00", "0.100", stock = 10)
        val orderId = createOrder(customer, product to 2)
        val version = version(orderId)
        clock.setTo(Instant.parse("2026-12-15T10:05:00Z"))

        lateinit var confirmation: Future<Response>
        transactionTemplate.executeWithoutResult {
            jdbc.sql("SELECT id FROM orders WHERE id = :id FOR NO KEY UPDATE").param("id", orderId).query().listOfRows()
            confirmation = confirmOnAnotherThread(orderId)
            assertBlocked(confirmation)
            data.cancelOrderAndReleaseStock(orderId, "CUSTOMER_REQUEST")
        }
        val refused = confirmation.get(10, TimeUnit.SECONDS)

        assertThat(refused.status).isEqualTo(409)
        assertThat(refused.code).isEqualTo("INVALID_ORDER_STATUS")
        assertThat(JsonPath.read<String>(refused.body, "$.currentStatus")).isEqualTo("CANCELLED")
        assertThat(JsonPath.read<String>(refused.body, "$.detail"))
            .isEqualTo("Order $orderId is CANCELLED: only a PENDING order can be confirmed.")
        assertThat(storedOrder(orderId)).isEqualTo(StoredOrder("CANCELLED", "CUSTOMER_REQUEST", null))
        assertThat(version(orderId)).isEqualTo(version + 1)
        assertThat(data.stockOf(product)).isEqualTo(10)
    }

    private companion object {
        const val OBSERVATION_MILLIS = 500L
    }
}
