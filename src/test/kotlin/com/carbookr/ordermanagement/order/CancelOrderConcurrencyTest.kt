package com.carbookr.ordermanagement.order

import com.carbookr.ordermanagement.order.entity.CancellationReason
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
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * Concurrent cancellations: CA1 to CA3 and CA6 of CTT-19 (C20), which replace CA8 and CA9 of CTT-11.
 * Interleavings are forced by an enclosing transaction holding the order's lock while the API runs on another
 * thread; every wait is bounded, so an interlock fails the test instead of hanging it.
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

        fun json(path: String): Any? = JsonPath.read(body, path)
    }

    private data class StoredOrder(val status: Any?, val cancellationReason: Any?, val reservationExpiresAt: Any?, val version: Long)

    private fun storedOrder(orderId: Long): StoredOrder = data.orderRow(orderId).let {
        StoredOrder(it["status"], it["cancellation_reason"], it["reservation_expires_at"], (it["version"] as Number).toLong())
    }

    /** A PENDING order of 2 units of a product whose stock was 10 (8 after creation). */
    private fun pendingOrder(): Pair<Long, Long> {
        val customer = data.createCustomer("STANDARD")
        val product = data.createProduct("10.00", "0.100", stock = 10)
        val body = """{"customerId":$customer,"shippingZone":"FRANCE","lines":[{"productId":$product,"quantity":2}]}"""
        val response = mockMvc.perform(post("/orders").contentType(MediaType.APPLICATION_JSON).content(body)).andReturn().response
        assertThat(response.status).isEqualTo(201)
        assertThat(data.stockOf(product)).isEqualTo(8)
        return JsonPath.read<Number>(response.contentAsString, "$.id").toLong() to product
    }

    private fun at(instant: String) = clock.setTo(Instant.parse(instant))

    /** A request sent by the API on another thread, while the caller holds the order's lock. */
    private fun postOnAnotherThread(uri: String): Future<Response> = executor.submit<Response> {
        val response = mockMvc.perform(post(uri)).andReturn().response
        Response(response.status, response.contentAsString)
    }

    /** Observation wait of the test (not an application delay, C19-V2): the request must not have ended. */
    private fun assertBlocked(request: Future<Response>) {
        assertThatThrownBy { request.get(OBSERVATION_MILLIS, TimeUnit.MILLISECONDS) }
            .isInstanceOf(TimeoutException::class.java)
    }

    @Test
    fun `CTT-19 CA1 a cancellation waits for the one holding the order, then gets 409 INVALID_ORDER_STATUS, stock given back once`() {
        val (orderId, product) = pendingOrder()
        val before = storedOrder(orderId)
        at("2026-12-15T10:05:00Z")

        lateinit var second: Future<Response>
        val first = transactionTemplate.execute {
            val cancelled = orderService.cancelOrder(orderId) // nothing flushed: the order is locked by its read
            second = postOnAnotherThread("/orders/$orderId/cancel")
            assertBlocked(second)
            cancelled
        }
        val loser = second.get(10, TimeUnit.SECONDS)

        assertThat(first.status).isEqualTo(OrderStatus.CANCELLED)
        assertThat(first.cancellationReason).isEqualTo(CancellationReason.CUSTOMER_REQUEST)
        assertThat(first.reservationExpiresAt).isNull()
        assertThat(loser.status).isEqualTo(409)
        assertThat(loser.code).isEqualTo("INVALID_ORDER_STATUS")
        assertThat((loser.json("$.orderId") as Number).toLong()).isEqualTo(orderId)
        assertThat(loser.json("$.currentStatus")).isEqualTo("CANCELLED")
        assertThat(loser.json("$.detail"))
            .isEqualTo("Order $orderId is CANCELLED: only a PENDING or CONFIRMED order can be cancelled.")
        assertThat(storedOrder(orderId)).isEqualTo(StoredOrder("CANCELLED", "CUSTOMER_REQUEST", null, before.version + 1))
        assertThat(data.stockOf(product)).isEqualTo(10)
    }

    @Test
    fun `CTT-19 CA2 confirmation first, the cancellation waits, then cancels the CONFIRMED order and gives the stock back`() {
        val (orderId, product) = pendingOrder()
        val before = storedOrder(orderId)
        at("2026-12-15T10:05:00Z")

        lateinit var cancellation: Future<Response>
        val confirmed = transactionTemplate.execute {
            val response = orderService.confirmOrder(orderId) // nothing flushed: the order is locked by its read
            cancellation = postOnAnotherThread("/orders/$orderId/cancel")
            assertBlocked(cancellation)
            response
        }
        val cancelled = cancellation.get(10, TimeUnit.SECONDS)

        assertThat(confirmed.status).isEqualTo(OrderStatus.CONFIRMED)
        assertThat(confirmed.reservationExpiresAt).isNull()
        assertThat(cancelled.status).isEqualTo(200)
        assertThat(cancelled.json("$.status")).isEqualTo("CANCELLED")
        assertThat(cancelled.json("$.cancellationReason")).isEqualTo("CUSTOMER_REQUEST")
        assertThat(cancelled.json("$.reservationExpiresAt")).isNull()
        assertThat(cancelled.json("$.amount.total")).isEqualTo(20.00)
        assertThat(storedOrder(orderId)).isEqualTo(StoredOrder("CANCELLED", "CUSTOMER_REQUEST", null, before.version + 2))
        assertThat(data.stockOf(product)).isEqualTo(10)
    }

    @Test
    fun `CTT-19 CA3 cancellation first, the confirmation waits, then gets 409 INVALID_ORDER_STATUS and not RESERVATION_EXPIRED`() {
        val (orderId, product) = pendingOrder()
        val before = storedOrder(orderId)
        at("2026-12-15T10:20:00Z")

        lateinit var confirmation: Future<Response>
        val cancelled = transactionTemplate.execute {
            val response = orderService.cancelOrder(orderId) // nothing flushed: the order is locked by its read
            confirmation = postOnAnotherThread("/orders/$orderId/confirm")
            assertBlocked(confirmation)
            response
        }
        val refused = confirmation.get(10, TimeUnit.SECONDS)

        assertThat(cancelled.status).isEqualTo(OrderStatus.CANCELLED)
        assertThat(refused.status).isEqualTo(409)
        assertThat(refused.code).isEqualTo("INVALID_ORDER_STATUS")
        assertThat((refused.json("$.orderId") as Number).toLong()).isEqualTo(orderId)
        assertThat(refused.json("$.currentStatus")).isEqualTo("CANCELLED")
        assertThat(refused.json("$.detail")).isEqualTo("Order $orderId is CANCELLED: only a PENDING order can be confirmed.")
        assertThat(storedOrder(orderId)).isEqualTo(StoredOrder("CANCELLED", "CUSTOMER_REQUEST", null, before.version + 1))
        assertThat(data.stockOf(product)).isEqualTo(10)
    }

    /**
     * Safety net (C20-W4): T1 reads the order without lock, T2 confirms it and commits, then T1's write based on the
     * stale version is refused. The HTTP rendering (409 CONCURRENT_MODIFICATION) is tested by `ApiExceptionHandlerTest`.
     */
    @Test
    fun `CTT-19 CA6 a write based on a stale version of the order is refused and leaves the other write intact`() {
        val (orderId, product) = pendingOrder()
        val before = storedOrder(orderId)
        at("2026-12-15T10:05:00Z")

        assertThatThrownBy {
            transactionTemplate.executeWithoutResult {
                val stale = orderRepository.findById(orderId).orElseThrow()
                executor.submit { orderService.confirmOrder(orderId) }.get(10, TimeUnit.SECONDS)
                stale.cancel(Instant.now(clock))
            }
        }.isInstanceOf(ObjectOptimisticLockingFailureException::class.java)

        assertThat(storedOrder(orderId)).isEqualTo(StoredOrder("CONFIRMED", null, null, before.version + 1))
        assertThat(data.stockOf(product)).isEqualTo(8)
    }

    private companion object {
        const val OBSERVATION_MILLIS = 500L
    }
}
