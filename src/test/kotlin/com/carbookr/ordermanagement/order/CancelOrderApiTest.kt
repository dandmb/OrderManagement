package com.carbookr.ordermanagement.order

import com.carbookr.ordermanagement.support.MutableClock
import com.carbookr.ordermanagement.support.MutableClockConfiguration
import com.carbookr.ordermanagement.support.SqlStatementRecorder
import com.carbookr.ordermanagement.support.TestData
import com.carbookr.ordermanagement.support.TestcontainersConfiguration
import com.jayway.jsonpath.JsonPath
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.test.web.servlet.assertj.MockMvcTester
import org.springframework.test.web.servlet.assertj.MvcTestResult
import java.sql.Timestamp
import java.time.Instant
import java.time.OffsetDateTime

/** `POST /orders/{id}/cancel` (CTT-11, C16): criteria CA1 to CA7 of the story. */
@SpringBootTest(
    properties = [
        "spring.jpa.properties.hibernate.session_factory.statement_inspector=com.carbookr.ordermanagement.support.SqlStatementRecorder",
    ],
)
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration::class, MutableClockConfiguration::class)
class CancelOrderApiTest {

    @Autowired
    private lateinit var mockMvc: MockMvcTester

    @Autowired
    private lateinit var clock: MutableClock

    @Autowired
    private lateinit var jdbc: JdbcClient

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

    private fun createOrder(customerId: Long, vararg lines: Pair<Long, Int>): Long {
        val body = """{"customerId":$customerId,"shippingZone":"FRANCE","lines":[${
            lines.joinToString(",") { (productId, quantity) -> """{"productId":$productId,"quantity":$quantity}""" }
        }]}"""
        val result = mockMvc.post().uri("/orders").contentType(MediaType.APPLICATION_JSON).content(body).exchange()
        assertThat(result).hasStatus(HttpStatus.CREATED)
        return JsonPath.read<Number>(result.body(), "$.id").toLong()
    }

    private fun cancel(id: Any): MvcTestResult = mockMvc.post().uri("/orders/$id/cancel").exchange()

    private fun confirm(id: Any): MvcTestResult = mockMvc.post().uri("/orders/$id/confirm").exchange()

    private fun getOrder(id: Any): MvcTestResult = mockMvc.get().uri("/orders/$id").exchange()

    private fun at(instant: String) = clock.setTo(Instant.parse(instant))

    private fun MvcTestResult.body(): String = response.contentAsString

    private fun MvcTestResult.json(path: String): Any? = JsonPath.read(body(), path)

    private fun assertProblem(result: MvcTestResult, status: HttpStatus, code: String) {
        assertThat(result).hasStatus(status)
        assertThat(result).hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
        assertThat(result).bodyJson().extractingPath("$.status").isEqualTo(status.value())
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo(code)
        assertThat(result).bodyJson().extractingPath("$.title").asString().isNotBlank()
        assertThat(result).bodyJson().extractingPath("$.detail").asString().isNotBlank()
        assertThat(result.body()).doesNotContain("Exception", "com.carbookr", "org.springframework", "tools.jackson", "SQL", "trace")
    }

    private data class StoredOrder(val status: Any?, val cancellationReason: Any?, val reservationExpiresAt: Instant?, val version: Any?)

    /** Reads the order row directly in the database, in another transaction than the request. */
    private fun storedOrder(orderId: Long): StoredOrder = data.orderRow(orderId).let {
        val deadline = when (val value = it["reservation_expires_at"]) {
            null -> null
            is OffsetDateTime -> value.toInstant()
            is Timestamp -> value.toInstant()
            else -> error("unexpected type ${value::class}")
        }
        StoredOrder(it["status"], it["cancellation_reason"], deadline, it["version"])
    }

    // --- Nominal cancellation (L1, L3, A5) ------------------------------------------------------------------------

    @Test
    fun `CA1 a pending order with several products is cancelled by its customer and its stock is given back exactly`() {
        val customer = data.createCustomer("PREMIUM")
        val productA = data.createProduct("40.00", "0.500", stock = 10)
        val productB = data.createProduct("25.00", "0.300", stock = 5)
        val orderId = createOrder(customer, productB to 1, productA to 2)
        assertThat(listOf(data.stockOf(productA), data.stockOf(productB))).containsExactly(8, 4)
        at("2026-12-15T10:05:00Z")

        val result = cancel(orderId)

        assertThat(result).hasStatus(HttpStatus.OK)
        assertThat(result).hasContentTypeCompatibleWith(MediaType.APPLICATION_JSON)
        assertThat(result).bodyJson().isStrictlyEqualTo(
            """
            {
              "id": $orderId,
              "customer": { "id": $customer, "status": "PREMIUM" },
              "status": "CANCELLED",
              "shippingZone": "FRANCE",
              "lines": [
                { "productId": $productA, "quantity": 2, "unitPrice": 40.00, "unitWeightKg": 0.500, "lineAmount": 80.00 },
                { "productId": $productB, "quantity": 1, "unitPrice": 25.00, "unitWeightKg": 0.300, "lineAmount": 25.00 }
              ],
              "amount": { "subtotal": 105.00, "customerDiscount": 5.25, "volumeDiscount": 0.00, "shippingFee": 2.00, "total": 101.75 },
              "createdAt": "2026-12-15T10:00:00Z",
              "reservationExpiresAt": null,
              "cancellationReason": "CUSTOMER_REQUEST"
            }
            """,
        )
        assertThat(result.body()).contains("\"reservationExpiresAt\":null,\"cancellationReason\":\"CUSTOMER_REQUEST\"}")
        assertThat(listOf(data.stockOf(productA), data.stockOf(productB))).containsExactly(10, 5)
        assertThat(getOrder(orderId).body()).isEqualTo(result.body())
        val list = mockMvc.get().uri("/customers/$customer/orders").exchange()
        assertThat(JsonPath.read<List<String>>(list.body(), "$.content[*].status")).containsExactly("CANCELLED")
        assertThat(storedOrder(orderId).copy(version = null)).isEqualTo(StoredOrder("CANCELLED", "CUSTOMER_REQUEST", null, null))
    }

    @Test
    fun `CA2 a confirmed order is cancelled and its stock is given back`() {
        val customer = data.createCustomer("STANDARD")
        val product = data.createProduct("10.00", "0.100", stock = 10)
        val orderId = createOrder(customer, product to 3)
        at("2026-12-15T10:05:00Z")
        assertThat(confirm(orderId)).hasStatus(HttpStatus.OK)
        assertThat(data.stockOf(product)).isEqualTo(7)
        at("2026-12-15T10:30:00Z")

        val result = cancel(orderId)

        assertThat(result).hasStatus(HttpStatus.OK)
        assertThat(result.json("$.status")).isEqualTo("CANCELLED")
        assertThat(result.body()).contains("\"reservationExpiresAt\":null,\"cancellationReason\":\"CUSTOMER_REQUEST\"", "\"total\":30.00")
        assertThat(data.stockOf(product)).isEqualTo(10)
    }

    // --- 24-hour window (L2) --------------------------------------------------------------------------------------

    @Test
    fun `CA3 a cancellation at 23 h 59 min 59,999999 s is accepted`() {
        val customer = data.createCustomer("STANDARD")
        val product = data.createProduct("10.00", "0.100", stock = 10)
        val orderId = createOrder(customer, product to 2)
        at("2026-12-16T09:59:59.999999Z")

        val result = cancel(orderId)

        assertThat(result).hasStatus(HttpStatus.OK)
        assertThat(result.body()).contains("\"status\":\"CANCELLED\"", "\"cancellationReason\":\"CUSTOMER_REQUEST\"")
        assertThat(data.stockOf(product)).isEqualTo(10)
    }

    @ParameterizedTest(name = "confirmed first: {0}")
    @ValueSource(booleans = [false, true])
    fun `CA3 a cancellation at exactly 24 hours is a 409 CANCELLATION_WINDOW_EXPIRED and nothing is written`(confirmed: Boolean) {
        val customer = data.createCustomer("STANDARD")
        val product = data.createProduct("10.00", "0.100", stock = 10)
        val orderId = createOrder(customer, product to 2)
        if (confirmed) {
            at("2026-12-15T10:05:00Z")
            assertThat(confirm(orderId)).hasStatus(HttpStatus.OK)
        }
        val before = getOrder(orderId).body()
        val storedBefore = storedOrder(orderId)
        at("2026-12-16T10:00:00Z")

        val result = cancel(orderId)

        assertProblem(result, HttpStatus.CONFLICT, "CANCELLATION_WINDOW_EXPIRED")
        assertThat((result.json("$.orderId") as Number).toLong()).isEqualTo(orderId)
        assertThat(result.json("$.detail"))
            .isEqualTo("Order $orderId can no longer be cancelled: the 24-hour cancellation window ended at 2026-12-16T10:00:00Z.")
        assertThat(getOrder(orderId).body()).isEqualTo(before)
        val expected = if (confirmed) StoredOrder("CONFIRMED", null, null, storedBefore.version)
                       else StoredOrder("PENDING", null, Instant.parse("2026-12-15T10:15:00Z"), storedBefore.version)
        assertThat(storedOrder(orderId)).isEqualTo(expected)
        assertThat(data.stockOf(product)).isEqualTo(8)
    }

    // --- Expired reservation not processed by the job (L4) --------------------------------------------------------

    @Test
    fun `CA4 a pending order past its reservation is cancelled by its customer, and its stock given back only once`() {
        val customer = data.createCustomer("STANDARD")
        val product = data.createProduct("10.00", "0.100", stock = 10)
        val orderId = createOrder(customer, product to 3)
        at("2026-12-15T10:20:00Z")

        val first = cancel(orderId)

        assertThat(first).hasStatus(HttpStatus.OK)
        assertThat(first.body()).contains("\"reservationExpiresAt\":null,\"cancellationReason\":\"CUSTOMER_REQUEST\"")
        assertThat(data.stockOf(product)).isEqualTo(10)

        at("2026-12-15T10:21:00Z")
        val second = cancel(orderId)

        assertProblem(second, HttpStatus.CONFLICT, "INVALID_ORDER_STATUS")
        assertThat(data.stockOf(product)).isEqualTo(10)
    }

    // --- Already cancelled (L3: status checked before the window) -------------------------------------------------

    @Test
    fun `CA5 cancelling a cancelled order is a 409 INVALID_ORDER_STATUS, even after 24 hours, and nothing is written`() {
        val customer = data.createCustomer("STANDARD")
        val productA = data.createProduct("10.00", "0.100", stock = 10)
        val productB = data.createProduct("10.00", "0.100", stock = 10)
        val byCustomer = createOrder(customer, productA to 2)
        val byJob = createOrder(customer, productB to 2)
        at("2026-12-15T10:05:00Z")
        assertThat(cancel(byCustomer)).hasStatus(HttpStatus.OK)
        data.cancelOrderAndReleaseStock(byJob, "RESERVATION_EXPIRED")
        val before = mapOf(byCustomer to storedOrder(byCustomer), byJob to storedOrder(byJob))
        assertThat(before.values.map { it.cancellationReason }).containsExactly("CUSTOMER_REQUEST", "RESERVATION_EXPIRED")

        for (now in listOf("2026-12-15T10:30:00Z", "2026-12-16T10:00:00Z")) {
            at(now)
            for (orderId in listOf(byCustomer, byJob)) {
                val result = cancel(orderId)

                assertProblem(result, HttpStatus.CONFLICT, "INVALID_ORDER_STATUS")
                assertThat((result.json("$.orderId") as Number).toLong()).isEqualTo(orderId)
                assertThat(result.json("$.currentStatus")).isEqualTo("CANCELLED")
                assertThat(result.json("$.detail"))
                    .isEqualTo("Order $orderId is CANCELLED: only a PENDING or CONFIRMED order can be cancelled.")
                assertThat(storedOrder(orderId)).isEqualTo(before[orderId])
            }
        }
        assertThat(listOf(data.stockOf(productA), data.stockOf(productB))).containsExactly(10, 10)
    }

    // --- URL errors (C13) -----------------------------------------------------------------------------------------

    @ParameterizedTest(name = "/orders/{0}/cancel")
    @CsvSource(
        "abc, must be an integer",
        "1.5, must be an integer",
        "1e3, must be an integer",
        "9223372036854775808, must be an integer",
        "0, must be greater than 0",
        "-1, must be greater than 0",
    )
    fun `CA6 an invalid order id is a 400 VALIDATION_ERROR on the field id`(id: String, message: String) {
        val customer = data.createCustomer("STANDARD")
        val product = data.createProduct("10.00", "0.100", stock = 10)
        val orderId = createOrder(customer, product to 1)
        at("2026-12-15T10:05:00Z")

        val result = mockMvc.post().uri("/orders/$id/cancel").header(HttpHeaders.ACCEPT_LANGUAGE, "fr-FR").exchange()

        assertProblem(result, HttpStatus.BAD_REQUEST, "VALIDATION_ERROR")
        assertThat(JsonPath.read<List<String>>(result.body(), "$.errors[*].field")).containsExactly("id")
        assertThat(JsonPath.read<List<String>>(result.body(), "$.errors[*].message")).containsExactly(message)
        assertThat(getOrder(orderId).json("$.status")).isEqualTo("PENDING")
        assertThat(data.stockOf(product)).isEqualTo(9)
    }

    @Test
    fun `CA6 an unknown order is a 404 ORDER_NOT_FOUND, an unsupported method a 405, an unknown route a 404 NOT_FOUND`() {
        val customer = data.createCustomer("STANDARD")
        val product = data.createProduct("10.00", "0.100", stock = 10)
        val orderId = createOrder(customer, product to 1)
        at("2026-12-15T10:05:00Z")

        for (unknownId in listOf(Long.MAX_VALUE, orderId + 1_000_000)) {
            val result = cancel(unknownId)

            assertProblem(result, HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND")
            assertThat((result.json("$.orderId") as Number).toLong()).isEqualTo(unknownId)
            assertThat(result).bodyJson().extractingPath("$.detail").asString().contains("$unknownId")
        }
        assertProblem(mockMvc.get().uri("/orders/$orderId/cancel").exchange(), HttpStatus.METHOD_NOT_ALLOWED, "METHOD_NOT_ALLOWED")
        assertProblem(mockMvc.delete().uri("/orders/$orderId/cancel").exchange(), HttpStatus.METHOD_NOT_ALLOWED, "METHOD_NOT_ALLOWED")
        assertProblem(mockMvc.post().uri("/orders/$orderId/cancelx").exchange(), HttpStatus.NOT_FOUND, "NOT_FOUND")

        assertThat(getOrder(orderId).json("$.status")).isEqualTo("PENDING")
        assertThat(data.stockOf(product)).isEqualTo(9)
    }

    // --- Cancel then confirm (CA8 of CTT-10 replayed through the API) ----------------------------------------------

    @ParameterizedTest(name = "confirmed at {0}")
    @ValueSource(strings = ["2026-12-15T10:06:00Z", "2026-12-15T10:30:00Z"])
    fun `CA7 confirming an order cancelled by its customer is a 409 INVALID_ORDER_STATUS, even after 15 minutes`(now: String) {
        val customer = data.createCustomer("STANDARD")
        val product = data.createProduct("10.00", "0.100", stock = 10)
        val orderId = createOrder(customer, product to 1)
        at("2026-12-15T10:05:00Z")
        val cancelled = cancel(orderId)
        assertThat(cancelled).hasStatus(HttpStatus.OK)
        assertThat(data.stockOf(product)).isEqualTo(10)
        at(now)

        val result = confirm(orderId)

        assertProblem(result, HttpStatus.CONFLICT, "INVALID_ORDER_STATUS")
        assertThat((result.json("$.orderId") as Number).toLong()).isEqualTo(orderId)
        assertThat(result.json("$.currentStatus")).isEqualTo("CANCELLED")
        assertThat(result.json("$.detail")).isEqualTo("Order $orderId is CANCELLED: only a PENDING order can be confirmed.")
        assertThat(getOrder(orderId).body()).isEqualTo(cancelled.body())
        assertThat(data.stockOf(product)).isEqualTo(10)
    }

    // --- Performance and lock order (L5, CTT-19 CA5) ------------------------------------------------------------

    @Test
    fun `CTT-19 CA5 a cancellation locks the order alone, reads its lines, updates each stock, then updates the order last`() {
        val customer = data.createCustomer("PREMIUM")
        val productA = data.createProduct("40.00", "0.500", stock = 10)
        val productB = data.createProduct("25.00", "0.300", stock = 5)
        val orderId = createOrder(customer, productB to 1, productA to 2)
        at("2026-12-15T10:05:00Z")

        SqlStatementRecorder.clear()
        val result = cancel(orderId)
        val statements = SqlStatementRecorder.recorded().map { it.lowercase() }

        assertThat(result).hasStatus(HttpStatus.OK)
        assertThat(result).bodyJson().extractingPath("$.status").isEqualTo("CANCELLED")
        assertThat(result).bodyJson().extractingPath("$.cancellationReason").isEqualTo("CUSTOMER_REQUEST")
        assertThat(result).bodyJson().extractingPath("$.reservationExpiresAt").isNull()
        assertThat(result).bodyJson().extractingPath("$.amount.total").isEqualTo(101.75)
        assertThat(statements).hasSize(5)
        assertThat(statements[0]).startsWith("select").contains("from orders", "for no key update").doesNotContain("join")
        assertThat(statements[1]).startsWith("select").contains("from order_line").doesNotContain("for no key update")
        assertThat(statements.subList(2, 4)).allSatisfy { assertThat(it).startsWith("update product") }
        assertThat(statements[4]).startsWith("update orders")
        assertThat(statements).noneMatch { it.contains(" customer ") }
        assertThat(listOf(data.stockOf(productA), data.stockOf(productB))).containsExactly(10, 5)
    }

    @Test
    fun `CTT-19 CA5 a cancellation of a single product order runs 4 statements, the order updated last`() {
        val customer = data.createCustomer("PREMIUM")
        val productA = data.createProduct("40.00", "0.500", stock = 10)
        val orderId = createOrder(customer, productA to 2)
        at("2026-12-15T10:05:00Z")

        SqlStatementRecorder.clear()
        val result = cancel(orderId)
        val statements = SqlStatementRecorder.recorded().map { it.lowercase() }

        assertThat(result).hasStatus(HttpStatus.OK)
        assertThat(statements).hasSize(4)
        assertThat(statements[0]).startsWith("select").contains("from orders", "for no key update").doesNotContain("join")
        assertThat(statements[1]).startsWith("select").contains("from order_line")
        assertThat(statements[2]).startsWith("update product")
        assertThat(statements[3]).startsWith("update orders")
        assertThat(data.stockOf(productA)).isEqualTo(10)
    }
}
