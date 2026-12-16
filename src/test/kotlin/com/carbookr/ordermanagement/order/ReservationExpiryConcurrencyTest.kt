package com.carbookr.ordermanagement.order

import com.carbookr.ordermanagement.catalog.StockService
import com.carbookr.ordermanagement.order.entity.OrderStatus
import com.carbookr.ordermanagement.order.repository.OrderRepository
import com.carbookr.ordermanagement.order.service.OrderService
import com.carbookr.ordermanagement.order.service.ReservationExpiryJob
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
import org.junit.jupiter.api.extension.ExtendWith
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.system.CapturedOutput
import org.springframework.boot.test.system.OutputCaptureExtension
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.http.MediaType
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.mock.web.MockHttpServletResponse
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
 * The expiry job against itself and against the API (C17-J5b, J6): CA7 of CTT-17, CA3 and CA4 of CTT-18 (C19),
 * which replace CA8, and CA4 of CTT-19 (C20), which replaces CA9. Interleavings are forced by an enclosing
 * transaction holding the order's lock while the other side runs on another thread.
 * Every wait is bounded: an interlock would fail the test instead of hanging it.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration::class, MutableClockConfiguration::class)
@ExtendWith(OutputCaptureExtension::class)
class ReservationExpiryConcurrencyTest {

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
    private lateinit var stockService: StockService

    @Autowired
    private lateinit var transactionTemplate: TransactionTemplate

    private lateinit var data: TestData

    private lateinit var job: ReservationExpiryJob

    private val executor = Executors.newFixedThreadPool(2)

    @BeforeEach
    fun setUp() {
        data = TestData(jdbc)
        clock.setTo(MutableClockConfiguration.DEFAULT_INSTANT)
        job = ReservationExpiryJob(orderRepository, stockService, transactionTemplate, clock)
    }

    @AfterEach
    fun tearDown() {
        executor.shutdownNow()
        data.deleteCreated()
        clock.setTo(MutableClockConfiguration.DEFAULT_INSTANT)
    }

    private fun createOrder(customerId: Long, vararg lines: Pair<Long, Int>): Long {
        val body = """{"customerId":$customerId,"shippingZone":"FRANCE","lines":[${
            lines.joinToString(",") { (productId, quantity) -> """{"productId":$productId,"quantity":$quantity}""" }
        }]}"""
        val response = mockMvc.perform(post("/orders").contentType(MediaType.APPLICATION_JSON).content(body)).andReturn().response
        assertThat(response.status).isEqualTo(201)
        return JsonPath.read<Number>(response.contentAsString, "$.id").toLong()
    }

    private fun at(instant: String) = clock.setTo(Instant.parse(instant))

    private data class StoredOrder(val status: Any?, val cancellationReason: Any?, val reservationExpiresAt: Any?, val version: Any?)

    private fun storedOrder(orderId: Long): StoredOrder = data.orderRow(orderId).let {
        StoredOrder(it["status"], it["cancellation_reason"], it["reservation_expires_at"], it["version"])
    }

    /** A pass of the job on another thread, which must end without waiting for the caller's locks. */
    private fun passOnAnotherThread() = executor.submit { job.expireReservations() }.get(10, TimeUnit.SECONDS)

    @RepeatedTest(5)
    fun `CA7 two simultaneous passes expire each order once and give its stock back once`(output: CapturedOutput) {
        val customer = data.createCustomer("STANDARD")
        val productA = data.createProduct("10.00", "0.100", stock = 20)
        val orders = (1..10).map { createOrder(customer, productA to 2) }
        assertThat(data.stockOf(productA)).isEqualTo(0)
        at("2026-12-15T10:30:00Z")
        val start = CountDownLatch(1)

        val passes = (1..2).map { executor.submit { start.await(); job.expireReservations() } }
        start.countDown()
        passes.forEach { it.get(30, TimeUnit.SECONDS) }

        assertThat(orders.map(::storedOrder)).containsOnly(StoredOrder("CANCELLED", "RESERVATION_EXPIRED", null, 1L))
        assertThat(data.stockOf(productA)).isEqualTo(20)
        assertThat(output.all).doesNotContain("could not be expired")
    }

    /** CA3 and CA4 of CTT-18: a PENDING order of 2 units of a product whose stock was 10 (8 after creation). */
    private fun pendingOrderOfTwoUnits(): Pair<Long, Long> {
        val customer = data.createCustomer("STANDARD")
        val productA = data.createProduct("10.00", "0.100", stock = 10)
        val orderId = createOrder(customer, productA to 2)
        assertThat(data.stockOf(productA)).isEqualTo(8)
        return orderId to productA
    }

    /** A confirmation sent by the API on another thread, while the caller holds the order's lock. */
    private fun confirmOnAnotherThread(orderId: Long): Future<MockHttpServletResponse> =
        executor.submit<MockHttpServletResponse> { mockMvc.perform(post("/orders/$orderId/confirm")).andReturn().response }

    /** Observation wait of the test (not an application delay, C19-V2): the confirmation must not have ended. */
    private fun assertBlocked(confirmation: Future<*>) {
        assertThatThrownBy { confirmation.get(500, TimeUnit.MILLISECONDS) }.isInstanceOf(TimeoutException::class.java)
    }

    @Test
    fun `CTT-18 CA3 job first, the confirmation waits for the pass then gets 409 RESERVATION_EXPIRED, stock given back once`() {
        val (orderId, productA) = pendingOrderOfTwoUnits()
        at("2026-12-15T10:15:00Z")

        lateinit var confirmation: Future<MockHttpServletResponse>
        transactionTemplate.executeWithoutResult {
            job.expireReservations() // joins this transaction: the pass is suspended before its commit
            confirmation = confirmOnAnotherThread(orderId)
            assertBlocked(confirmation)
        }
        val refused = confirmation.get(10, TimeUnit.SECONDS)

        assertThat(refused.status).isEqualTo(409)
        assertThat(JsonPath.read<String>(refused.contentAsString, "$.code")).isEqualTo("RESERVATION_EXPIRED")
        assertThat(JsonPath.read<Number>(refused.contentAsString, "$.orderId").toLong()).isEqualTo(orderId)
        assertThat(JsonPath.read<String>(refused.contentAsString, "$.detail")).isEqualTo(
            "Order $orderId can no longer be confirmed: its stock reservation expired at 2026-12-15T10:15:00Z.",
        )
        assertThat(storedOrder(orderId)).isEqualTo(StoredOrder("CANCELLED", "RESERVATION_EXPIRED", null, 1L))
        assertThat(data.stockOf(productA)).isEqualTo(10)
    }

    @Test
    fun `CTT-18 CA4 confirmation first, the pass skips the order it holds, then finds it CONFIRMED`(output: CapturedOutput) {
        val (orderId, productA) = pendingOrderOfTwoUnits()

        val confirmed = transactionTemplate.execute {
            at("2026-12-15T10:14:59.999999Z")
            val response = orderService.confirmOrder(orderId) // nothing flushed: the order is locked by its read
            at("2026-12-15T10:15:00Z")
            passOnAnotherThread()
            response
        }

        assertThat(output.all).doesNotContain("Reservation expiry")
        assertThat(confirmed.status).isEqualTo(OrderStatus.CONFIRMED)
        assertThat(confirmed.reservationExpiresAt).isNull()
        assertThat(storedOrder(orderId)).isEqualTo(StoredOrder("CONFIRMED", null, null, 1L))
        assertThat(data.stockOf(productA)).isEqualTo(8)
        at("2026-12-15T10:16:00Z")
        job.expireReservations()
        assertThat(storedOrder(orderId)).isEqualTo(StoredOrder("CONFIRMED", null, null, 1L))
        assertThat(data.stockOf(productA)).isEqualTo(8)
    }

    /** A cancellation sent by the API on another thread, while the caller holds the order's lock. */
    private fun cancelOnAnotherThread(orderId: Long): Future<MockHttpServletResponse> =
        executor.submit<MockHttpServletResponse> { mockMvc.perform(post("/orders/$orderId/cancel")).andReturn().response }

    @Test
    fun `CTT-19 CA4a job first, the cancellation waits for the pass then gets 409 INVALID_ORDER_STATUS, stock given back once`() {
        val (orderId, productA) = pendingOrderOfTwoUnits()
        at("2026-12-15T10:20:00Z")

        lateinit var cancellation: Future<MockHttpServletResponse>
        transactionTemplate.executeWithoutResult {
            job.expireReservations() // joins this transaction: the pass is suspended before its commit
            cancellation = cancelOnAnotherThread(orderId)
            assertBlocked(cancellation)
        }
        val refused = cancellation.get(10, TimeUnit.SECONDS)

        assertThat(refused.status).isEqualTo(409)
        assertThat(JsonPath.read<String>(refused.contentAsString, "$.code")).isEqualTo("INVALID_ORDER_STATUS")
        assertThat(JsonPath.read<String>(refused.contentAsString, "$.currentStatus")).isEqualTo("CANCELLED")
        assertThat(JsonPath.read<String>(refused.contentAsString, "$.detail"))
            .isEqualTo("Order $orderId is CANCELLED: only a PENDING or CONFIRMED order can be cancelled.")
        assertThat(storedOrder(orderId)).isEqualTo(StoredOrder("CANCELLED", "RESERVATION_EXPIRED", null, 1L))
        assertThat(data.stockOf(productA)).isEqualTo(10)
    }

    @Test
    fun `CTT-19 CA4b cancellation first, the pass skips the order it holds, the next pass leaves it untouched`(output: CapturedOutput) {
        val (orderId, productA) = pendingOrderOfTwoUnits()
        at("2026-12-15T10:20:00Z")

        val cancelled = transactionTemplate.execute {
            val response = orderService.cancelOrder(orderId) // nothing flushed: the order is locked by its read
            passOnAnotherThread()
            response
        }

        assertThat(output.all).doesNotContain("Reservation expiry")
        assertThat(cancelled.status).isEqualTo(OrderStatus.CANCELLED)
        assertThat(storedOrder(orderId)).isEqualTo(StoredOrder("CANCELLED", "CUSTOMER_REQUEST", null, 1L))
        assertThat(data.stockOf(productA)).isEqualTo(10)
        at("2026-12-15T10:21:00Z")
        job.expireReservations()
        assertThat(storedOrder(orderId)).isEqualTo(StoredOrder("CANCELLED", "CUSTOMER_REQUEST", null, 1L))
        assertThat(data.stockOf(productA)).isEqualTo(10)
    }

    /**
     * Burst (C20-W2): a pass and cancellations of 20 orders sharing two products, at the same time. Each order ends in
     * one of the two cancelled states; a cancellation either wins (200) or reads the pass's state (409
     * INVALID_ORDER_STATUS), never a version conflict nor a 500; the stock is given back once; no interlock.
     */
    @RepeatedTest(5)
    fun `CTT-19 a pass and cancellations of many orders at the same time give one exact outcome per order, stock given back once`(
        output: CapturedOutput,
    ) {
        val customer = data.createCustomer("STANDARD")
        val productA = data.createProduct("10.00", "0.100", stock = 40)
        val productB = data.createProduct("20.00", "0.200", stock = 20)
        val orders = (1..20).map { createOrder(customer, productA to 2, productB to 1) }
        assertThat(listOf(data.stockOf(productA), data.stockOf(productB))).containsExactly(0, 0)
        at("2026-12-15T10:20:00Z")
        val start = CountDownLatch(1)

        val pass = executor.submit { start.await(); job.expireReservations() }
        val cancellations = executor.submit<List<MockHttpServletResponse>> {
            start.await()
            orders.map { mockMvc.perform(post("/orders/$it/cancel")).andReturn().response }
        }
        start.countDown()
        pass.get(30, TimeUnit.SECONDS)
        val responses = cancellations.get(30, TimeUnit.SECONDS)

        orders.zip(responses).forEach { (orderId, response) ->
            if (response.status == 200) {
                assertThat(storedOrder(orderId)).isEqualTo(StoredOrder("CANCELLED", "CUSTOMER_REQUEST", null, 1L))
            } else {
                assertThat(response.status).isEqualTo(409)
                assertThat(JsonPath.read<String>(response.contentAsString, "$.code")).isEqualTo("INVALID_ORDER_STATUS")
                assertThat(storedOrder(orderId)).isEqualTo(StoredOrder("CANCELLED", "RESERVATION_EXPIRED", null, 1L))
            }
        }
        assertThat(listOf(data.stockOf(productA), data.stockOf(productB))).containsExactly(40, 20)
        assertThat(output.all).doesNotContain("could not be expired").doesNotContain("database unavailable")
    }
}
