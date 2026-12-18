package com.carbookr.ordermanagement.order

import com.carbookr.ordermanagement.catalog.StockService
import com.carbookr.ordermanagement.catalog.repository.ProductRepository
import com.carbookr.ordermanagement.order.repository.OrderRepository
import com.carbookr.ordermanagement.order.service.ReservationExpiryJob
import com.carbookr.ordermanagement.support.MutableClock
import com.carbookr.ordermanagement.support.MutableClockConfiguration
import com.carbookr.ordermanagement.support.SqlStatementRecorder
import com.carbookr.ordermanagement.support.TestData
import com.carbookr.ordermanagement.support.TestcontainersConfiguration
import com.carbookr.ordermanagement.support.body
import com.carbookr.ordermanagement.support.createOrder
import com.carbookr.ordermanagement.support.storedInstant
import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.system.CapturedOutput
import org.springframework.boot.test.system.OutputCaptureExtension
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.test.web.servlet.assertj.MockMvcTester
import org.springframework.test.web.servlet.assertj.MvcTestResult
import org.springframework.transaction.CannotCreateTransactionException
import org.springframework.transaction.support.TransactionCallback
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant

/**
 * Reservation expiry job (CTT-17): criteria CA1 to CA6 of the story. The scheduler is disabled in tests:
 * each pass is a direct call of [ReservationExpiryJob.expireReservations] with the controlled clock.
 */
@SpringBootTest(
    properties = [
        "spring.jpa.properties.hibernate.session_factory.statement_inspector=com.carbookr.ordermanagement.support.SqlStatementRecorder",
    ],
)
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration::class, MutableClockConfiguration::class)
@ExtendWith(OutputCaptureExtension::class)
class ReservationExpiryJobTest {

    @Autowired
    private lateinit var mockMvc: MockMvcTester

    @Autowired
    private lateinit var clock: MutableClock

    @Autowired
    private lateinit var jdbc: JdbcClient

    @Autowired
    private lateinit var orderRepository: OrderRepository

    @Autowired
    private lateinit var stockService: StockService

    @Autowired
    private lateinit var productRepository: ProductRepository

    @Autowired
    private lateinit var transactionTemplate: TransactionTemplate

    private lateinit var data: TestData

    private lateinit var meterRegistry: SimpleMeterRegistry

    private lateinit var job: ReservationExpiryJob

    @BeforeEach
    fun setUp() {
        data = TestData(jdbc)
        clock.setTo(MutableClockConfiguration.DEFAULT_INSTANT)
        meterRegistry = SimpleMeterRegistry()
        job = ReservationExpiryJob(orderRepository, stockService, transactionTemplate, clock, meterRegistry)
    }

    @AfterEach
    fun tearDown() {
        data.deleteCreated()
        clock.setTo(MutableClockConfiguration.DEFAULT_INSTANT)
    }

    private fun getOrder(id: Long): MvcTestResult = mockMvc.get().uri("/orders/$id").exchange()

    private fun at(instant: String) = clock.setTo(Instant.parse(instant))

    private data class StoredOrder(val status: Any?, val cancellationReason: Any?, val reservationExpiresAt: Instant?, val version: Any?)

    private fun storedOrder(orderId: Long): StoredOrder = data.orderRow(orderId).let {
        StoredOrder(it["status"], it["cancellation_reason"], storedInstant(it["reservation_expires_at"]), it["version"])
    }

    private fun expired(version: Long = 1) = StoredOrder("CANCELLED", "RESERVATION_EXPIRED", null, version)

    /** Output written since [from], to check the logs of one pass only. */
    private fun CapturedOutput.since(from: Int): String = all.substring(from)

    @Test
    fun `CA1 an expired pending order with several products is cancelled as expired and its stock is given back exactly`() {
        val customer = data.createCustomer("PREMIUM")
        val productA = data.createProduct("40.00", "0.500", stock = 10)
        val productB = data.createProduct("25.00", "0.300", stock = 5)
        val orderId = mockMvc.createOrder(customer, productB to 1, productA to 2)
        assertThat(listOf(data.stockOf(productA), data.stockOf(productB))).containsExactly(8, 4)
        at("2026-12-15T10:20:00Z")

        job.expireReservations()

        val result = getOrder(orderId)
        assertThat(result).hasStatus(HttpStatus.OK)
        assertThat(result).bodyJson().extractingPath("$.status").isEqualTo("CANCELLED")
        assertThat(result).bodyJson().extractingPath("$.cancellationReason").isEqualTo("RESERVATION_EXPIRED")
        assertThat(result).bodyJson().extractingPath("$.createdAt").isEqualTo("2026-12-15T10:00:00Z")
        assertThat(result.body()).contains("\"reservationExpiresAt\":null")
        assertThat(result).bodyJson().extractingPath("$.amount").isEqualTo(
            mapOf("subtotal" to 105.00, "customerDiscount" to 5.25, "volumeDiscount" to 0.00, "shippingFee" to 2.00, "total" to 101.75),
        )
        assertThat(storedOrder(orderId)).isEqualTo(expired())
        assertThat(listOf(data.stockOf(productA), data.stockOf(productB))).containsExactly(10, 5)
    }

    @Test
    fun `CA2 an order is left untouched one microsecond before its deadline and expired at exactly 15 minutes, logged only then`(
        output: CapturedOutput,
    ) {
        val customer = data.createCustomer("STANDARD")
        val productA = data.createProduct("10.00", "0.100", stock = 10)
        val orderId = mockMvc.createOrder(customer, productA to 2)
        val pending = storedOrder(orderId)
        assertThat(pending).isEqualTo(StoredOrder("PENDING", null, Instant.parse("2026-12-15T10:15:00Z"), 0L))

        at("2026-12-15T10:14:59.999999Z")
        val beforeFirstPass = output.all.length
        job.expireReservations()

        assertThat(storedOrder(orderId)).isEqualTo(pending)
        assertThat(data.stockOf(productA)).isEqualTo(8)
        assertThat(output.since(beforeFirstPass)).doesNotContain(LOG_PREFIX)

        at("2026-12-15T10:15:00Z")
        val beforeSecondPass = output.all.length
        job.expireReservations()

        assertThat(storedOrder(orderId)).isEqualTo(expired())
        assertThat(data.stockOf(productA)).isEqualTo(10)
        assertThat(output.since(beforeSecondPass)).contains("INFO").contains("$LOG_PREFIX 1 order(s) cancelled")
    }

    @Test
    fun `CA3 confirmed and cancelled orders are never touched, only the pending one is expired`() {
        val customer = data.createCustomer("STANDARD")
        val productA = data.createProduct("10.00", "0.100", stock = 10)
        val confirmed = mockMvc.createOrder(customer, productA to 1)
        val cancelled = mockMvc.createOrder(customer, productA to 2)
        val pending = mockMvc.createOrder(customer, productA to 1)
        at("2026-12-15T10:05:00Z")
        assertThat(mockMvc.post().uri("/orders/$confirmed/confirm").exchange()).hasStatus(HttpStatus.OK)
        assertThat(mockMvc.post().uri("/orders/$cancelled/cancel").exchange()).hasStatus(HttpStatus.OK)
        assertThat(data.stockOf(productA)).isEqualTo(8)
        at("2026-12-15T10:30:00Z")

        job.expireReservations()

        assertThat(storedOrder(confirmed)).isEqualTo(StoredOrder("CONFIRMED", null, null, 1L))
        assertThat(storedOrder(cancelled)).isEqualTo(StoredOrder("CANCELLED", "CUSTOMER_REQUEST", null, 1L))
        assertThat(storedOrder(pending)).isEqualTo(expired())
        assertThat(data.stockOf(productA)).isEqualTo(9)
    }

    @Test
    fun `CA4 a pass expires at most 100 orders, the oldest deadlines first`(output: CapturedOutput) {
        val customer = data.createCustomer("STANDARD")
        val productA = data.createProduct("10.00", "0.100", stock = 101)
        val orders = (1..101).map { n ->
            clock.setTo(MutableClockConfiguration.DEFAULT_INSTANT.plusSeconds(n.toLong()))
            mockMvc.createOrder(customer, productA to 1)
        }
        assertThat(data.stockOf(productA)).isEqualTo(0)
        at("2026-12-15T10:30:00Z")

        job.expireReservations()

        assertThat(orders.take(100).map(::storedOrder)).allMatch {
            it.status == "CANCELLED" &&
                it.cancellationReason == "RESERVATION_EXPIRED"
        }
        assertThat(storedOrder(orders.last())).isEqualTo(StoredOrder("PENDING", null, Instant.parse("2026-12-15T10:16:41Z"), 0L))
        assertThat(data.stockOf(productA)).isEqualTo(100)

        job.expireReservations()

        assertThat(storedOrder(orders.last())).isEqualTo(expired())
        assertThat(data.stockOf(productA)).isEqualTo(101)

        val beforeThirdPass = output.all.length
        job.expireReservations()

        assertThat(orders.map(::storedOrder)).allMatch { it == expired() }
        assertThat(data.stockOf(productA)).isEqualTo(101)
        assertThat(output.since(beforeThirdPass)).doesNotContain(LOG_PREFIX)
    }

    /** Test double: the release of [productId] fails, the other products are released by the real catalog. */
    private class StockServiceFailingFor(private val productId: Long, productRepository: ProductRepository) :
        StockService(productRepository) {
        override fun release(quantities: Map<Long, Int>) {
            check(productId !in quantities) { "simulated stock release failure of product $productId" }
            super.release(quantities)
        }
    }

    @Test
    fun `CA5 a failure on one order is logged and does not stop the others, the order is retried at the next pass`(
        output: CapturedOutput,
    ) {
        val customer = data.createCustomer("STANDARD")
        val productA = data.createProduct("10.00", "0.100", stock = 10)
        val productB = data.createProduct("10.00", "0.100", stock = 5)
        val productC = data.createProduct("10.00", "0.100", stock = 7)
        val order1 = mockMvc.createOrder(customer, productA to 2)
        at("2026-12-15T10:01:00Z")
        val order2 = mockMvc.createOrder(customer, productB to 1)
        at("2026-12-15T10:02:00Z")
        val order3 = mockMvc.createOrder(customer, productC to 3)
        assertThat(listOf(data.stockOf(productA), data.stockOf(productB), data.stockOf(productC))).containsExactly(8, 4, 4)
        val order2Before = storedOrder(order2)
        at("2026-12-15T10:30:00Z")
        val failingJob =
            ReservationExpiryJob(
                orderRepository,
                StockServiceFailingFor(productB, productRepository),
                transactionTemplate,
                clock,
                meterRegistry,
            )
        val beforeFirstPass = output.all.length

        failingJob.expireReservations()

        assertThat(storedOrder(order1)).isEqualTo(expired())
        assertThat(storedOrder(order3)).isEqualTo(expired())
        assertThat(storedOrder(order2)).isEqualTo(order2Before)
        assertThat(order2Before).isEqualTo(StoredOrder("PENDING", null, Instant.parse("2026-12-15T10:16:00Z"), 0L))
        assertThat(listOf(data.stockOf(productA), data.stockOf(productB), data.stockOf(productC))).containsExactly(10, 4, 7)
        assertThat(output.since(beforeFirstPass))
            .contains("ERROR")
            .contains("$LOG_PREFIX order $order2 could not be expired")
            .contains("simulated stock release failure of product $productB")
            .contains("$LOG_PREFIX 2 order(s) cancelled")

        job.expireReservations()

        assertThat(storedOrder(order2)).isEqualTo(expired())
        assertThat(data.stockOf(productB)).isEqualTo(5)
    }

    /**
     * Test double: from the [failingFrom]-th transaction on, opening it fails as when the database is down
     * (observed: `CannotCreateTransactionException` once the connection pool times out).
     */
    private class TransactionTemplateUnavailableFrom(private val failingFrom: Int, delegate: TransactionTemplate) :
        TransactionTemplate(checkNotNull(delegate.transactionManager)) {
        private var calls = 0

        override fun <T> execute(action: TransactionCallback<T>): T {
            calls++
            if (calls >= failingFrom) throw CannotCreateTransactionException("simulated: connection is not available")
            return super.execute(action)
        }
    }

    @Test
    fun `a database outage during a pass logs a single error and interrupts it, the next pass expires the remaining orders`(
        output: CapturedOutput,
    ) {
        val customer = data.createCustomer("STANDARD")
        val productA = data.createProduct("10.00", "0.100", stock = 10)
        val order1 = mockMvc.createOrder(customer, productA to 1)
        at("2026-12-15T10:01:00Z")
        val order2 = mockMvc.createOrder(customer, productA to 2)
        at("2026-12-15T10:02:00Z")
        val order3 = mockMvc.createOrder(customer, productA to 3)
        val order2Before = storedOrder(order2)
        val order3Before = storedOrder(order3)
        at("2026-12-15T10:30:00Z")
        val failingJob =
            ReservationExpiryJob(
                orderRepository,
                stockService,
                TransactionTemplateUnavailableFrom(2, transactionTemplate),
                clock,
                meterRegistry,
            )
        val beforeFirstPass = output.all.length

        failingJob.expireReservations()

        assertThat(storedOrder(order1)).isEqualTo(expired())
        assertThat(storedOrder(order2)).isEqualTo(order2Before)
        assertThat(storedOrder(order3)).isEqualTo(order3Before)
        assertThat(data.stockOf(productA)).isEqualTo(5)
        val firstPass = output.since(beforeFirstPass)
        assertThat(firstPass.lines().filter { "ERROR" in it })
            .singleElement().asString().contains("$LOG_PREFIX database unavailable, pass interrupted")
        assertThat(firstPass).doesNotContain("could not be expired")

        job.expireReservations()

        assertThat(listOf(order1, order2, order3).map(::storedOrder)).allMatch { it == expired() }
        assertThat(data.stockOf(productA)).isEqualTo(10)
    }

    @Test
    fun `CA6 an order expired by the job can be neither confirmed nor cancelled and its stock is never given back again`() {
        val customer = data.createCustomer("STANDARD")
        val productA = data.createProduct("10.00", "0.100", stock = 10)
        val orderId = mockMvc.createOrder(customer, productA to 2)
        at("2026-12-15T10:20:00Z")
        job.expireReservations()
        assertThat(data.stockOf(productA)).isEqualTo(10)
        at("2026-12-15T10:21:00Z")

        val confirm = mockMvc.post().uri("/orders/$orderId/confirm").exchange()
        val cancel = mockMvc.post().uri("/orders/$orderId/cancel").exchange()

        assertThat(confirm).hasStatus(HttpStatus.CONFLICT)
        assertThat(confirm).bodyJson().extractingPath("$.code").isEqualTo("RESERVATION_EXPIRED")
        assertThat(confirm).bodyJson().extractingPath("$.orderId").isEqualTo(orderId.toInt())
        assertThat(confirm).bodyJson().extractingPath("$.detail")
            .isEqualTo("Order $orderId can no longer be confirmed: its stock reservation expired at 2026-12-15T10:15:00Z.")
        assertThat(cancel).hasStatus(HttpStatus.CONFLICT)
        assertThat(cancel).bodyJson().extractingPath("$.code").isEqualTo("INVALID_ORDER_STATUS")
        assertThat(cancel).bodyJson().extractingPath("$.orderId").isEqualTo(orderId.toInt())
        assertThat(cancel).bodyJson().extractingPath("$.currentStatus").isEqualTo("CANCELLED")
        assertThat(cancel).bodyJson().extractingPath("$.detail")
            .isEqualTo("Order $orderId is CANCELLED: only a PENDING or CONFIRMED order can be cancelled.")
        assertThat(storedOrder(orderId)).isEqualTo(expired())
        assertThat(data.stockOf(productA)).isEqualTo(10)
    }

    /**
     * The candidates are read without lock, oldest deadline first, at most 100; then each order is locked
     * alone with SKIP LOCKED (PostgreSQL refuses FOR UPDATE on the nullable side of a LEFT JOIN), its lines are loaded
     * and the products updated by ascending id; the order, locked since its read, is updated at the commit.
     */
    @Test
    fun `a pass reads the candidates without lock, then locks each order alone, updates its products and the order at commit`() {
        val customer = data.createCustomer("STANDARD")
        val productA = data.createProduct("10.00", "0.100", stock = 10)
        val productB = data.createProduct("20.00", "0.200", stock = 5)
        mockMvc.createOrder(customer, productA to 2, productB to 1)
        at("2026-12-15T10:20:00Z")
        SqlStatementRecorder.clear()

        job.expireReservations()

        val statements = SqlStatementRecorder.recorded().map { it.lowercase() }
        assertThat(statements).hasSize(6)
        val (candidates, lock, lines) = statements
        assertThat(candidates).isEqualTo(
            "select o1_0.id from orders o1_0 where o1_0.status='pending' and o1_0.reservation_expires_at<=? " +
                "order by o1_0.reservation_expires_at,o1_0.id fetch first ? rows only",
        )
        assertThat(lock)
            .startsWith("select o1_0.id,")
            .endsWith(
                "from orders o1_0 where o1_0.id=? and o1_0.status='pending' and o1_0.reservation_expires_at<=? for no key update of o1_0 skip locked",
            )
            .doesNotContain("join")
        assertThat(lines).contains("from order_line").doesNotContain("for ")
        assertThat(statements.last()).startsWith("update orders set").endsWith("where id=? and version=?")
        assertThat(statements.subList(3, 5)).containsOnly("update product p1_0 set stock_quantity=(p1_0.stock_quantity+?) where p1_0.id=?")
    }

    @Test
    fun `each pass is timed and counts the orders it expires, a pass without expired order counts none`() {
        val customer = data.createCustomer("STANDARD")
        val productA = data.createProduct("10.00", "0.100", stock = 10)
        mockMvc.createOrder(customer, productA to 1)
        at("2026-12-15T10:05:00Z")
        mockMvc.createOrder(customer, productA to 1)
        at("2026-12-15T10:16:00Z")

        job.expireReservations()

        assertThat(meterRegistry.get("orders.reservations.expired").counter().count()).isEqualTo(1.0)
        assertThat(meterRegistry.get("orders.reservation.expiry.pass").timer().count()).isEqualTo(1)

        job.expireReservations()

        assertThat(meterRegistry.get("orders.reservations.expired").counter().count()).isEqualTo(1.0)
        assertThat(meterRegistry.get("orders.reservation.expiry.pass").timer().count()).isEqualTo(2)
    }

    companion object {
        private const val LOG_PREFIX = "Reservation expiry:"
    }
}
