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
import org.springframework.orm.ObjectOptimisticLockingFailureException
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Simultaneous cancellations, and cancellation against confirmation (C16-L7, CA8, CA9). The HTTP tests accept every
 * code allowed by the story, depending on the interleaving; the strict version conflict is forced by two interleaved
 * transactions.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration::class, MutableClockConfiguration::class)
class CancelOrderConcurrencyTest {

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

    private data class StoredOrder(val status: Any?, val cancellationReason: Any?, val reservationExpiresAt: Any?)

    private fun storedOrder(orderId: Long): StoredOrder = data.orderRow(orderId).let {
        StoredOrder(it["status"], it["cancellation_reason"], it["reservation_expires_at"])
    }

    /** A PENDING order of 2 units of a product whose stock was 10 (8 after creation), the clock moved to 10:05. */
    private fun pendingOrder(): Pair<Long, Long> {
        val customer = data.createCustomer("STANDARD")
        val product = data.createProduct("10.00", "0.100", stock = 10)
        val body = """{"customerId":$customer,"shippingZone":"FRANCE","lines":[{"productId":$product,"quantity":2}]}"""
        val response = mockMvc.perform(post("/orders").contentType(MediaType.APPLICATION_JSON).content(body)).andReturn().response
        assertThat(response.status).isEqualTo(201)
        assertThat(data.stockOf(product)).isEqualTo(8)
        clock.setTo(Instant.parse("2026-12-15T10:05:00Z"))
        return JsonPath.read<Number>(response.contentAsString, "$.id").toLong() to product
    }

    /** Every request waits on a common start latch, then all run at once, each on its own thread. */
    private fun postSimultaneously(uris: List<String>): List<Response> {
        val executor = Executors.newFixedThreadPool(uris.size)
        try {
            val start = CountDownLatch(1)
            val futures = uris.map { uri ->
                executor.submit<Response> {
                    start.await()
                    val response = mockMvc.perform(post(uri)).andReturn().response
                    Response(response.status, response.contentAsString)
                }
            }
            start.countDown()
            return futures.map { it.get(30, TimeUnit.SECONDS) }
        } finally {
            executor.shutdownNow()
        }
    }

    @RepeatedTest(5)
    fun `CA8 two simultaneous cancellations, exactly one succeeds and the stock is given back once`() {
        val (orderId, product) = pendingOrder()

        val responses = postSimultaneously(listOf("/orders/$orderId/cancel", "/orders/$orderId/cancel"))

        assertThat(responses.map { it.status }).containsExactlyInAnyOrder(200, 409)
        assertThat(responses.single { it.status == 200 }.body).contains("\"status\":\"CANCELLED\"")
        assertThat(responses.single { it.status == 409 }.code).isIn("CONCURRENT_MODIFICATION", "INVALID_ORDER_STATUS")
        assertThat(storedOrder(orderId)).isEqualTo(StoredOrder("CANCELLED", "CUSTOMER_REQUEST", null))
        assertThat(data.stockOf(product)).isEqualTo(10)
    }

    @RepeatedTest(5)
    fun `CA9 a cancellation and a confirmation at the same time end in one of the two consistent states`() {
        val (orderId, product) = pendingOrder()

        val (cancel, confirm) = postSimultaneously(listOf("/orders/$orderId/cancel", "/orders/$orderId/confirm"))

        assertThat(listOf(cancel.status, confirm.status)).allMatch { it == 200 || it == 409 }
        assertThat(listOfNotNull(cancel.code, confirm.code))
            .allMatch { it == "CONCURRENT_MODIFICATION" || it == "INVALID_ORDER_STATUS" }
        if (cancel.status == 200) {
            // Confirmation refused, or confirmed first then cancelled.
            assertThat(storedOrder(orderId)).isEqualTo(StoredOrder("CANCELLED", "CUSTOMER_REQUEST", null))
            assertThat(data.stockOf(product)).isEqualTo(10)
        } else {
            assertThat(cancel.code).isEqualTo("CONCURRENT_MODIFICATION")
            assertThat(confirm.status).isEqualTo(200)
            assertThat(storedOrder(orderId)).isEqualTo(StoredOrder("CONFIRMED", null, null))
            assertThat(data.stockOf(product)).isEqualTo(8)
        }
    }

    /**
     * Forced interleaving (L7): an enclosing transaction reads the PENDING order, another cancellation commits on
     * another thread, then the cancellation joining the enclosing transaction cancels the order it read: its versioned
     * UPDATE, flushed before the release, matches no row, so the stock is never given back again and the whole
     * transaction is rolled back. The HTTP rendering (409 CONCURRENT_MODIFICATION) is tested by `ApiExceptionHandlerTest`.
     */
    @Test
    fun `CA8 a cancellation of an order read before another cancellation committed fails on its version and gives nothing back`() {
        val (orderId, product) = pendingOrder()
        val executor = Executors.newSingleThreadExecutor()

        try {
            assertThatThrownBy {
                transactionTemplate.executeWithoutResult {
                    assertThat(orderRepository.findWithLinesById(orderId)?.status).isEqualTo(OrderStatus.PENDING)
                    executor.submit { orderService.cancelOrder(orderId) }.get(30, TimeUnit.SECONDS)
                    orderService.cancelOrder(orderId)
                }
            }.isInstanceOf(ObjectOptimisticLockingFailureException::class.java)
        } finally {
            executor.shutdownNow()
        }

        assertThat(storedOrder(orderId)).isEqualTo(StoredOrder("CANCELLED", "CUSTOMER_REQUEST", null))
        assertThat(data.stockOf(product)).isEqualTo(10)
    }
}
