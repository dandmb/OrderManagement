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
import org.springframework.orm.ObjectOptimisticLockingFailureException
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Simultaneous confirmations (C15-K7, CA13, CA14). CA13 accepts both codes allowed by Q15, depending on the
 * interleaving; the strict version conflict is forced by two interleaved transactions (K7).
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

    @BeforeEach
    fun setUp() {
        data = TestData(jdbc)
        clock.setTo(MutableClockConfiguration.DEFAULT_INSTANT)
    }

    @AfterEach
    fun tearDown() {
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
    fun `CA13 two simultaneous confirmations of a pending order, exactly one succeeds and the stock is unchanged`() {
        val customer = data.createCustomer("STANDARD")
        val product = data.createProduct("10.00", "0.100", stock = 10)
        val orderId = createOrder(customer, product to 2)
        clock.setTo(Instant.parse("2026-12-15T10:05:00Z"))

        val responses = confirmSimultaneously(listOf(orderId, orderId))

        assertThat(responses.map { it.status }).containsExactlyInAnyOrder(200, 409)
        assertThat(responses.single { it.status == 200 }.body).contains("\"status\":\"CONFIRMED\"")
        val loser = responses.single { it.status == 409 }
        assertThat(loser.code).isIn("CONCURRENT_MODIFICATION", "INVALID_ORDER_STATUS")
        if (loser.code == "INVALID_ORDER_STATUS") assertThat(loser.body).contains("\"currentStatus\":\"CONFIRMED\"")
        assertThat(storedOrder(orderId)).isEqualTo(StoredOrder("CONFIRMED", null, null))
        assertThat(data.stockOf(product)).isEqualTo(8)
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

    /**
     * Forced interleaving (K7): an enclosing transaction reads the PENDING order, another confirmation commits on
     * another thread, then the confirmation joining the enclosing transaction updates the order it read: its
     * versioned UPDATE matches no row at commit. The HTTP rendering (409 CONCURRENT_MODIFICATION) is tested by
     * `ApiExceptionHandlerTest`.
     */
    @Test
    fun `K7 confirming a pending order read before another confirmation committed fails on its version`() {
        val customer = data.createCustomer("STANDARD")
        val product = data.createProduct("10.00", "0.100", stock = 10)
        val orderId = createOrder(customer, product to 3)
        clock.setTo(Instant.parse("2026-12-15T10:05:00Z"))
        val executor = Executors.newSingleThreadExecutor()

        try {
            assertThatThrownBy {
                transactionTemplate.executeWithoutResult {
                    assertThat(orderRepository.findWithLinesById(orderId)?.status).isEqualTo(OrderStatus.PENDING)
                    executor.submit { orderService.confirmOrder(orderId) }.get(30, TimeUnit.SECONDS)
                    orderService.confirmOrder(orderId)
                }
            }.isInstanceOf(ObjectOptimisticLockingFailureException::class.java)
        } finally {
            executor.shutdownNow()
        }

        assertThat(storedOrder(orderId)).isEqualTo(StoredOrder("CONFIRMED", null, null))
        assertThat(data.stockOf(product)).isEqualTo(7)
    }
}
