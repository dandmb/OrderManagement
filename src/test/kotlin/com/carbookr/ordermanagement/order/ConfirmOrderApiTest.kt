package com.carbookr.ordermanagement.order

import com.carbookr.ordermanagement.support.MutableClock
import com.carbookr.ordermanagement.support.MutableClockConfiguration
import com.carbookr.ordermanagement.support.SqlStatementRecorder
import com.carbookr.ordermanagement.support.TestData
import com.carbookr.ordermanagement.support.TestcontainersConfiguration
import com.jayway.jsonpath.JsonPath
import jakarta.persistence.EntityManagerFactory
import org.assertj.core.api.Assertions.assertThat
import org.hibernate.SessionFactory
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

/** `POST /orders/{id}/confirm` (CTT-10, C15): criteria CA1 to CA12 of the story. */
@SpringBootTest(
    properties = [
        "spring.jpa.properties.hibernate.generate_statistics=true",
        "logging.level.org.hibernate.engine.internal.StatisticalLoggingSessionEventListener=WARN",
        "spring.jpa.properties.hibernate.session_factory.statement_inspector=com.carbookr.ordermanagement.support.SqlStatementRecorder",
    ],
)
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration::class, MutableClockConfiguration::class)
class ConfirmOrderApiTest {

    @Autowired
    private lateinit var mockMvc: MockMvcTester

    @Autowired
    private lateinit var clock: MutableClock

    @Autowired
    private lateinit var jdbc: JdbcClient

    @Autowired
    private lateinit var entityManagerFactory: EntityManagerFactory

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

    private fun postOrder(customerId: Long, vararg lines: Pair<Long, Int>): MvcTestResult {
        val body = """{"customerId":$customerId,"shippingZone":"FRANCE","lines":[${
            lines.joinToString(",") { (productId, quantity) -> """{"productId":$productId,"quantity":$quantity}""" }
        }]}"""
        val result = mockMvc.post().uri("/orders").contentType(MediaType.APPLICATION_JSON).content(body).exchange()
        assertThat(result).hasStatus(HttpStatus.CREATED)
        return result
    }

    private fun createOrder(customerId: Long, vararg lines: Pair<Long, Int>): Long = postOrder(customerId, *lines).orderId()

    private fun confirm(id: Any): MvcTestResult = mockMvc.post().uri("/orders/$id/confirm").exchange()

    private fun getOrder(id: Any): MvcTestResult = mockMvc.get().uri("/orders/$id").exchange()

    private fun at(instant: String) = clock.setTo(Instant.parse(instant))

    private fun MvcTestResult.body(): String = response.contentAsString

    private fun MvcTestResult.orderId(): Long = JsonPath.read<Number>(body(), "$.id").toLong()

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

    /** Reads the order row directly in the database, in another transaction than the confirmation. */
    private fun storedStatusAndReason(orderId: Long): Pair<Any?, Any?> =
        data.orderRow(orderId).let { it["status"] to it["cancellation_reason"] }

    private fun storedDeadline(orderId: Long): Instant? = when (val value = data.orderRow(orderId)["reservation_expires_at"]) {
        null -> null
        is OffsetDateTime -> value.toInstant()
        is Timestamp -> value.toInstant()
        else -> error("unexpected type ${value::class}")
    }

    // --- Nominal confirmation ------------------------------------------------------------------------------------

    @Test
    fun `CA1 a pending order confirmed within 15 minutes is confirmed, without deadline, amounts and stock unchanged`() {
        val customer = data.createCustomer("PREMIUM")
        val productA = data.createProduct("40.00", "0.500", stock = 10)
        val productB = data.createProduct("25.00", "0.300", stock = 5)
        val created = postOrder(customer, productB to 1, productA to 2)
        assertThat(created.body()).contains("\"cancellationReason\":null")
        at("2026-12-15T10:05:00Z")

        val result = confirm(created.orderId())

        assertThat(result).hasStatus(HttpStatus.OK)
        assertThat(result).hasContentTypeCompatibleWith(MediaType.APPLICATION_JSON)
        assertThat(result).bodyJson().isStrictlyEqualTo(
            """
            {
              "id": ${created.orderId()},
              "customer": { "id": $customer, "status": "PREMIUM" },
              "status": "CONFIRMED",
              "shippingZone": "FRANCE",
              "lines": [
                { "productId": $productA, "quantity": 2, "unitPrice": 40.00, "unitWeightKg": 0.500, "lineAmount": 80.00 },
                { "productId": $productB, "quantity": 1, "unitPrice": 25.00, "unitWeightKg": 0.300, "lineAmount": 25.00 }
              ],
              "amount": { "subtotal": 105.00, "customerDiscount": 5.25, "volumeDiscount": 0.00, "shippingFee": 2.00, "total": 101.75 },
              "createdAt": "2026-12-15T10:00:00Z",
              "reservationExpiresAt": null,
              "cancellationReason": null
            }
            """,
        )
        assertThat(result.body()).contains("\"reservationExpiresAt\":null,\"cancellationReason\":null}")
        assertThat(data.stockOf(productA)).isEqualTo(8)
        assertThat(data.stockOf(productB)).isEqualTo(4)
        assertThat(getOrder(created.orderId()).body()).isEqualTo(result.body())
        assertThat(storedStatusAndReason(created.orderId())).isEqualTo("CONFIRMED" to null)
        assertThat(storedDeadline(created.orderId())).isNull()
    }

    @Test
    fun `CA2 a confirmation at 14 min 59,999999 s is accepted`() {
        val customer = data.createCustomer("STANDARD")
        val product = data.createProduct("10.00", "0.100", stock = 10)
        val orderId = createOrder(customer, product to 1)
        at("2026-12-15T10:14:59.999999Z")

        val result = confirm(orderId)

        assertThat(result).hasStatus(HttpStatus.OK)
        assertThat(result.json("$.status")).isEqualTo("CONFIRMED")
        assertThat(result.body()).contains("\"reservationExpiresAt\":null,\"cancellationReason\":null", "\"total\":10.00")
        assertThat(data.stockOf(product)).isEqualTo(9)
    }

    // --- Expired reservation: refused, nothing written (C15b) ----------------------------------------------------

    @ParameterizedTest(name = "confirmed at {0}")
    @ValueSource(strings = ["2026-12-15T10:15:00Z", "2026-12-15T10:15:00.000001Z"])
    fun `CA3 a confirmation at or after 15 minutes is a 409 RESERVATION_EXPIRED and leaves the order and the stock unchanged`(
        now: String,
    ) {
        val customer = data.createCustomer("STANDARD")
        val product = data.createProduct("10.00", "0.100", stock = 10)
        val orderId = createOrder(customer, product to 1)
        val before = getOrder(orderId).body()
        val versionBefore = data.orderRow(orderId)["version"]
        at(now)

        val result = confirm(orderId)

        assertProblem(result, HttpStatus.CONFLICT, "RESERVATION_EXPIRED")
        assertThat((result.json("$.orderId") as Number).toLong()).isEqualTo(orderId)
        assertThat(result.json("$.detail"))
            .isEqualTo("Order $orderId can no longer be confirmed: its stock reservation expired at 2026-12-15T10:15:00Z.")
        assertThat(getOrder(orderId).body()).isEqualTo(before).contains("\"status\":\"PENDING\"")
        assertThat(storedStatusAndReason(orderId)).isEqualTo("PENDING" to null)
        assertThat(storedDeadline(orderId)).isEqualTo(Instant.parse("2026-12-15T10:15:00Z"))
        assertThat(data.orderRow(orderId)["version"]).isEqualTo(versionBefore)
        assertThat(data.stockOf(product)).isEqualTo(9)
    }

    @Test
    fun `CA4 and CA5 an expired order with several products is refused each time, order and stock unchanged`() {
        val customer = data.createCustomer("STANDARD")
        val productA = data.createProduct("40.00", "0.500", stock = 10)
        val productB = data.createProduct("25.00", "0.300", stock = 2)
        val orderId = createOrder(customer, productB to 2, productA to 3)
        val before = getOrder(orderId).body()
        assertThat(listOf(data.stockOf(productA), data.stockOf(productB))).containsExactly(7, 0)

        for (attempt in listOf("2026-12-15T10:20:00Z", "2026-12-15T10:20:00Z", "2026-12-15T10:45:00Z")) {
            at(attempt)
            val result = confirm(orderId)

            assertProblem(result, HttpStatus.CONFLICT, "RESERVATION_EXPIRED")
            assertThat((result.json("$.orderId") as Number).toLong()).isEqualTo(orderId)
            assertThat(listOf(data.stockOf(productA), data.stockOf(productB))).containsExactly(7, 0)
            assertThat(getOrder(orderId).body()).isEqualTo(before)
        }
        val read = getOrder(orderId)
        assertThat(read.json("$.status")).isEqualTo("PENDING")
        assertThat(read.body()).contains("\"total\":161.50")
        val list = mockMvc.get().uri("/customers/$customer/orders").exchange()
        val element = Regex("\\{\"id\":$orderId,.*?\"cancellationReason\":null}").find(list.body())?.value
        assertThat(element).isEqualTo(before)
    }

    @Test
    fun `CA6 an order already cancelled as expired is a 409 RESERVATION_EXPIRED and its stock is untouched`() {
        val customer = data.createCustomer("STANDARD")
        val product = data.createProduct("10.00", "0.100", stock = 10)
        val orderId = createOrder(customer, product to 2)
        data.cancelOrderAndReleaseStock(orderId, "RESERVATION_EXPIRED")
        val before = getOrder(orderId).body()
        // C16b: a cancelled order has no deadline any more, the message derives it from the creation.
        assertThat(before).contains("\"reservationExpiresAt\":null")
        at("2026-12-15T10:30:00Z")

        val result = confirm(orderId)

        assertProblem(result, HttpStatus.CONFLICT, "RESERVATION_EXPIRED")
        assertThat(result.json("$.detail"))
            .isEqualTo("Order $orderId can no longer be confirmed: its stock reservation expired at 2026-12-15T10:15:00Z.")
        assertThat(data.stockOf(product)).isEqualTo(10)
        assertThat(getOrder(orderId).body()).isEqualTo(before)
    }

    // --- Status that cannot be confirmed (K4) --------------------------------------------------------------------

    @ParameterizedTest(name = "confirmed again at {0}")
    @ValueSource(strings = ["2026-12-15T10:06:00Z", "2026-12-15T10:30:00Z"])
    fun `CA7 a confirmed order is a 409 INVALID_ORDER_STATUS with its current status, even after the original deadline`(now: String) {
        val customer = data.createCustomer("STANDARD")
        val product = data.createProduct("10.00", "0.100", stock = 10)
        val orderId = createOrder(customer, product to 1)
        at("2026-12-15T10:05:00Z")
        val confirmed = confirm(orderId)
        assertThat(confirmed).hasStatus(HttpStatus.OK)
        at(now)

        val result = confirm(orderId)

        assertProblem(result, HttpStatus.CONFLICT, "INVALID_ORDER_STATUS")
        assertThat((result.json("$.orderId") as Number).toLong()).isEqualTo(orderId)
        assertThat(result.json("$.currentStatus")).isEqualTo("CONFIRMED")
        assertThat(result.json("$.detail")).isEqualTo("Order $orderId is CONFIRMED: only a PENDING order can be confirmed.")
        assertThat(getOrder(orderId).body()).isEqualTo(confirmed.body())
        assertThat(data.stockOf(product)).isEqualTo(9)
    }

    // CA8 (confirming an order cancelled by its customer) is covered by CA7 of CancelOrderApiTest (CTT-11).

    // --- URL errors (C13) ----------------------------------------------------------------------------------------

    @ParameterizedTest(name = "/orders/{0}/confirm")
    @CsvSource(
        "abc, must be an integer",
        "1.5, must be an integer",
        "1e3, must be an integer",
        "9223372036854775808, must be an integer",
        "0, must be greater than 0",
        "-1, must be greater than 0",
    )
    fun `CA9 an invalid order id is a 400 VALIDATION_ERROR on the field id`(id: String, message: String) {
        val customer = data.createCustomer("STANDARD")
        val product = data.createProduct("10.00", "0.100", stock = 10)
        val orderId = createOrder(customer, product to 1)

        val result = mockMvc.post().uri("/orders/$id/confirm").header(HttpHeaders.ACCEPT_LANGUAGE, "fr-FR").exchange()

        assertProblem(result, HttpStatus.BAD_REQUEST, "VALIDATION_ERROR")
        assertThat(JsonPath.read<List<String>>(result.body(), "$.errors[*].field")).containsExactly("id")
        assertThat(JsonPath.read<List<String>>(result.body(), "$.errors[*].message")).containsExactly(message)
        assertThat(getOrder(orderId).json("$.status")).isEqualTo("PENDING")
        assertThat(data.stockOf(product)).isEqualTo(9)
    }

    @Test
    fun `CA9 an unknown order is a 404 ORDER_NOT_FOUND naming the order id`() {
        val customer = data.createCustomer("STANDARD")
        val product = data.createProduct("10.00", "0.100", stock = 10)
        val orderId = createOrder(customer, product to 1)

        for (unknownId in listOf(Long.MAX_VALUE, orderId + 1_000_000)) {
            val result = confirm(unknownId)

            assertProblem(result, HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND")
            assertThat((result.json("$.orderId") as Number).toLong()).isEqualTo(unknownId)
            assertThat(result).bodyJson().extractingPath("$.detail").asString().contains("$unknownId")
        }
        assertThat(getOrder(orderId).json("$.status")).isEqualTo("PENDING")
        assertThat(data.stockOf(product)).isEqualTo(9)
    }

    @Test
    fun `CA10 an unsupported method is a 405, an unknown route a 404 NOT_FOUND, and no read cancels an expired order`() {
        val customer = data.createCustomer("STANDARD")
        val product = data.createProduct("10.00", "0.100", stock = 10)
        val orderId = createOrder(customer, product to 1)
        at("2026-12-15T10:20:00Z")

        assertProblem(mockMvc.get().uri("/orders/$orderId/confirm").exchange(), HttpStatus.METHOD_NOT_ALLOWED, "METHOD_NOT_ALLOWED")
        assertProblem(mockMvc.delete().uri("/orders/$orderId/confirm").exchange(), HttpStatus.METHOD_NOT_ALLOWED, "METHOD_NOT_ALLOWED")
        assertProblem(mockMvc.post().uri("/orders/$orderId/confirmx").exchange(), HttpStatus.NOT_FOUND, "NOT_FOUND")

        assertThat(getOrder(orderId).json("$.status")).isEqualTo("PENDING")
        assertThat(storedStatusAndReason(orderId)).isEqualTo("PENDING" to null)
        assertThat(data.stockOf(product)).isEqualTo(9)
    }

    @Test
    fun `Q14 a body or a content type sent with the confirmation is ignored`() {
        val customer = data.createCustomer("STANDARD")
        val product = data.createProduct("10.00", "0.100", stock = 10)
        val orderId = createOrder(customer, product to 1)

        val result = mockMvc.post().uri("/orders/$orderId/confirm")
            .contentType(MediaType.TEXT_PLAIN).content("not json {").exchange()

        assertThat(result).hasStatus(HttpStatus.OK)
        assertThat(result.json("$.status")).isEqualTo("CONFIRMED")
    }

    // --- Contract C10 extended on every route (K5) ---------------------------------------------------------------

    @Test
    fun `CA12 every route returns the same extended contract, nullable fields always present`() {
        val customer = data.createCustomer("STANDARD")
        val product = data.createProduct("10.00", "0.100", stock = 10)
        val o1 = createOrder(customer, product to 1)
        at("2026-12-15T10:01:00Z")
        val o2 = createOrder(customer, product to 1)
        at("2026-12-15T10:02:00Z")
        val o3 = createOrder(customer, product to 1)
        at("2026-12-15T10:10:00Z")
        assertThat(confirm(o2)).hasStatus(HttpStatus.OK)
        at("2026-12-15T10:20:00Z")
        assertProblem(confirm(o3), HttpStatus.CONFLICT, "RESERVATION_EXPIRED")

        val list = mockMvc.get().uri("/customers/$customer/orders").exchange()

        assertThat(list).hasStatus(HttpStatus.OK)
        assertThat(list.json("$.totalElements")).isEqualTo(3)
        assertThat(list.json("$.totalPages")).isEqualTo(1)
        assertThat(JsonPath.read<List<Number>>(list.body(), "$.content[*].id").map { it.toLong() }).containsExactly(o3, o2, o1)
        assertThat(JsonPath.read<List<String>>(list.body(), "$.content[*].status")).containsExactly("PENDING", "CONFIRMED", "PENDING")
        assertThat(JsonPath.read<List<String?>>(list.body(), "$.content[*].cancellationReason"))
            .containsExactly(null, null, null)
        assertThat(JsonPath.read<List<String?>>(list.body(), "$.content[*].reservationExpiresAt"))
            .containsExactly("2026-12-15T10:17:00Z", null, "2026-12-15T10:15:00Z")
        for ((index, id) in listOf(o3, o2, o1).withIndex()) {
            val element = Regex("\\{\"id\":$id,.*?\"cancellationReason\":(null|\"[A-Z_]+\")}").find(list.body())?.value
            assertThat(element).describedAs("element $index").isEqualTo(getOrder(id).body())
        }
        assertThat(JsonPath.read<List<Double>>(list.body(), "$.content[*].amount.total")).containsOnly(10.0)
        assertThat(data.stockOf(product)).isEqualTo(7)
    }

    // --- Performance (no N+1) -----------------------------------------------------------------------------------

    @Test
    fun `a confirmation runs the same small number of SQL statements whatever the number of lines`() {
        val customer = data.createCustomer("STANDARD")
        val products = (1..20).map { data.createProduct("10.00", "0.100", stock = 5) }
        val oneLine = createOrder(customer, products.first() to 1)
        val twentyLines = createOrder(customer, *products.map { it to 1 }.toTypedArray())
        val statistics = entityManagerFactory.unwrap(SessionFactory::class.java).statistics

        statistics.clear()
        assertThat(confirm(oneLine)).hasStatus(HttpStatus.OK)
        val oneLineStatements = statistics.prepareStatementCount
        statistics.clear()
        val twentyLinesResult = confirm(twentyLines)
        val twentyLinesStatements = statistics.prepareStatementCount

        assertThat(twentyLinesResult).hasStatus(HttpStatus.OK)
        assertThat(twentyLinesResult).bodyJson().extractingPath("$.lines").asArray().hasSize(20)
        // One locking SELECT of the order alone, one SELECT of its lines, one UPDATE of the order (CTT-18, C19-V1).
        assertThat(oneLineStatements).isEqualTo(3)
        assertThat(twentyLinesStatements).isEqualTo(oneLineStatements)
    }

    @Test
    fun `CTT-18 CA6 a confirmation locks the order alone, then reads its lines, then updates it`() {
        val customer = data.createCustomer("PREMIUM")
        val productA = data.createProduct("40.00", "0.500", stock = 10)
        val productB = data.createProduct("25.00", "0.300", stock = 5)
        val orderId = createOrder(customer, productB to 1, productA to 2)
        at("2026-12-15T10:05:00Z")

        SqlStatementRecorder.clear()
        val result = confirm(orderId)
        val statements = SqlStatementRecorder.recorded().map { it.lowercase() }

        assertThat(result).hasStatus(HttpStatus.OK)
        assertThat(result).bodyJson().extractingPath("$.amount.total").isEqualTo(101.75)
        assertThat(statements).hasSize(3)
        assertThat(statements[0]).startsWith("select").contains("from orders", "for no key update").doesNotContain("join")
        assertThat(statements[1]).startsWith("select").contains("from order_line").doesNotContain("for no key update")
        assertThat(statements[2]).startsWith("update orders")
        assertThat(statements).noneMatch { it.contains(" product") || it.contains(" customer ") }
        assertThat(listOf(data.stockOf(productA), data.stockOf(productB))).containsExactly(8, 4)
    }
}
