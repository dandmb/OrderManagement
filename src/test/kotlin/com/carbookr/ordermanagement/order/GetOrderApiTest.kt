package com.carbookr.ordermanagement.order

import com.carbookr.ordermanagement.support.MutableClock
import com.carbookr.ordermanagement.support.MutableClockConfiguration
import com.carbookr.ordermanagement.support.SqlStatementRecorder
import com.carbookr.ordermanagement.support.TestData
import com.carbookr.ordermanagement.support.TestcontainersConfiguration
import com.carbookr.ordermanagement.support.assertProblem
import com.carbookr.ordermanagement.support.body
import com.carbookr.ordermanagement.support.orderId
import com.carbookr.ordermanagement.support.postOrderCreated
import com.jayway.jsonpath.JsonPath
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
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
import java.math.BigDecimal
import java.net.URI
import java.time.Instant

@SpringBootTest(
    properties = [
        "spring.jpa.properties.hibernate.session_factory.statement_inspector=com.carbookr.ordermanagement.support.SqlStatementRecorder",
    ],
)
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration::class, MutableClockConfiguration::class)
class GetOrderApiTest {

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
    fun tearDown() = data.deleteCreated()

    private fun getOrder(id: Any): MvcTestResult = mockMvc.get().uri("/orders/$id").exchange()

    // --- Nominal read --------------------------------------------------------------------------------------------

    @Test
    fun `an existing order is returned with exactly the body of its creation`() {
        clock.setTo(Instant.parse("2026-12-15T10:00:00.123456789Z"))
        val customer = data.createCustomer("PREMIUM")
        val productA = data.createProduct("40.00", "0.500", stock = 10)
        val productB = data.createProduct("25.00", "0.300", stock = 5)
        val created = mockMvc.postOrderCreated(customer, productB to 1, productA to 2)

        val result = mockMvc.get().uri(checkNotNull(created.response.getHeader("Location"))).exchange()

        assertThat(result).hasStatus(HttpStatus.OK)
        assertThat(result).hasContentTypeCompatibleWith(MediaType.APPLICATION_JSON)
        assertThat(result.body()).isEqualTo(created.body())
        assertThat(result).bodyJson().isStrictlyEqualTo(
            """
            {
              "id": ${created.orderId()},
              "customer": { "id": $customer, "status": "PREMIUM" },
              "status": "PENDING",
              "shippingZone": "FRANCE",
              "lines": [
                { "productId": $productA, "quantity": 2, "unitPrice": 40.00, "unitWeightKg": 0.500, "lineAmount": 80.00 },
                { "productId": $productB, "quantity": 1, "unitPrice": 25.00, "unitWeightKg": 0.300, "lineAmount": 25.00 }
              ],
              "amount": { "subtotal": 105.00, "customerDiscount": 5.25, "volumeDiscount": 0.00, "shippingFee": 2.00, "total": 101.75 },
              "createdAt": "2026-12-15T10:00:00.123456Z",
              "reservationExpiresAt": "2026-12-15T10:15:00.123456Z",
              "cancellationReason": null
            }
            """,
        )
    }

    @Test
    fun `lines are returned by ascending product id even when stored in another order`() {
        val customer = data.createCustomer("STANDARD")
        val productA = data.createProduct("10.00", "0.100", stock = 5)
        val productB = data.createProduct("20.00", "0.100", stock = 5)
        val orderId = jdbc.sql(
            """
            INSERT INTO orders (customer_id, customer_status, status, shipping_zone, subtotal, customer_discount,
                                volume_discount, shipping_fee, total, version, created_at, reservation_expires_at)
            VALUES (:customer, 'STANDARD', 'PENDING', 'FRANCE', 30.00, 0.00, 0.00, 0.00, 30.00, 0,
                    TIMESTAMPTZ '2026-12-15 10:00:00Z', TIMESTAMPTZ '2026-12-15 10:15:00Z')
            RETURNING id
            """,
        ).param("customer", customer).query(Long::class.java).single()
        // The line with the smallest id carries the greatest product id: insertion order cannot explain the result.
        for ((productId, price) in listOf(productB to "20.00", productA to "10.00")) {
            jdbc.sql(
                """
                INSERT INTO order_line (order_id, product_id, quantity, unit_price, unit_weight_kg, line_amount)
                VALUES (:order, :product, 1, :price, 0.100, :price)
                """,
            ).param("order", orderId).param("product", productId).param("price", BigDecimal(price)).update()
        }

        val result = getOrder(orderId)

        assertThat(result).hasStatus(HttpStatus.OK)
        assertThat(JsonPath.read<List<Number>>(result.body(), "$.lines[*].productId").map { it.toLong() })
            .containsExactly(productA, productB)
    }

    @Test
    fun `the customer status, prices, weights and amounts are read as stored, never recomputed`() {
        val customer = data.createCustomer("STANDARD")
        val product = data.createProduct("20.00", "0.500", stock = 10)
        val created = mockMvc.postOrderCreated(customer, product to 1)
        data.updateCustomerStatus(customer, "VIP")
        data.updateProduct(product, "30.00", "1.500")

        val result = getOrder(created.orderId())

        assertThat(result).hasStatus(HttpStatus.OK)
        assertThat(result.body()).isEqualTo(created.body())
        assertThat(result.body()).contains(
            "\"status\":\"STANDARD\"",
            "\"unitPrice\":20.00",
            "\"unitWeightKg\":0.500",
            "\"shippingFee\":0.00",
            "\"total\":20.00",
        )
    }

    @Test
    fun `amounts are read with 2 decimals on both sides of the volume discount threshold, 100,00 and 100,01`() {
        val customer = data.createCustomer("STANDARD")
        val atThreshold = mockMvc.postOrderCreated(customer, data.createProduct("100.00", "1.000", stock = 5) to 1)
        val aboveThreshold = mockMvc.postOrderCreated(customer, data.createProduct("100.01", "1.001", stock = 5) to 1)

        val atResult = getOrder(atThreshold.orderId())
        val aboveResult = getOrder(aboveThreshold.orderId())

        assertThat(atResult.body()).isEqualTo(atThreshold.body()).contains(
            "\"unitPrice\":100.00",
            "\"unitWeightKg\":1.000",
            "\"amount\":{\"subtotal\":100.00,\"customerDiscount\":0.00,\"volumeDiscount\":0.00,\"shippingFee\":0.00,\"total\":100.00}",
        )
        assertThat(aboveResult.body()).isEqualTo(aboveThreshold.body()).contains(
            "\"unitPrice\":100.01",
            "\"unitWeightKg\":1.001",
            "\"amount\":{\"subtotal\":100.01,\"customerDiscount\":0.00,\"volumeDiscount\":5.00,\"shippingFee\":2.00,\"total\":97.01}",
        )
    }

    // --- Errors ---------------------------------------------------------------------------------------------------

    @Test
    fun `an unknown order is a 404 ORDER_NOT_FOUND naming the order id`() {
        val customer = data.createCustomer("STANDARD")
        val product = data.createProduct("10.00", "0.100", stock = 5)
        val created = mockMvc.postOrderCreated(customer, product to 1)

        for (unknownId in listOf(Long.MAX_VALUE, created.orderId() + 1_000_000)) {
            val result = getOrder(unknownId)

            assertProblem(result, HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND")
            assertThat(JsonPath.read<Number>(result.body(), "$.orderId").toLong()).isEqualTo(unknownId)
            assertThat(result).bodyJson().extractingPath("$.detail").asString().contains("$unknownId")
        }
        assertThat(data.orderCountOf(customer)).isEqualTo(1)
    }

    @ParameterizedTest(name = "/orders/{0}")
    @CsvSource(
        "abc, must be an integer",
        "1.5, must be an integer",
        "1e3, must be an integer",
        "9223372036854775808, must be an integer",
        "0, must be greater than 0",
        "-1, must be greater than 0",
    )
    fun `an invalid order id is a 400 VALIDATION_ERROR on the field id, in English whatever the locale`(id: String, message: String) {
        val result = mockMvc.get().uri("/orders/$id").header(HttpHeaders.ACCEPT_LANGUAGE, "fr-FR").exchange()

        assertProblem(result, HttpStatus.BAD_REQUEST, "VALIDATION_ERROR")
        assertThat(JsonPath.read<List<String>>(result.body(), "$.errors[*].field")).containsExactly("id")
        assertThat(JsonPath.read<List<String>>(result.body(), "$.errors[*].message")).containsExactly(message)
        assertThat(result).bodyJson().extractingPath("$.detail").asString().contains("id")
    }

    // Spring would convert these notations to a Long (decimal, hexadecimal, trimmed): read strictly as in C14 instead.
    @ParameterizedTest(name = "/orders/{0}<order id in base {1}>")
    @CsvSource("0x, 16", "%23, 16", "%20, 10")
    fun `an order id in hexadecimal or with a space is a 400 must be an integer, even when it designates an existing order`(
        prefix: String,
        radix: Int,
    ) {
        val customer = data.createCustomer("STANDARD")
        val orderId = mockMvc.postOrderCreated(customer, data.createProduct("10.00", "0.100", stock = 5) to 1).orderId()

        val result = mockMvc.get().uri(URI.create("/orders/$prefix${orderId.toString(radix)}")).exchange()

        assertProblem(result, HttpStatus.BAD_REQUEST, "VALIDATION_ERROR")
        assertThat(JsonPath.read<List<String>>(result.body(), "$.errors[*].field")).containsExactly("id")
        assertThat(JsonPath.read<List<String>>(result.body(), "$.errors[*].message")).containsExactly("must be an integer")
    }

    @Test
    fun `an unknown route is a 404 NOT_FOUND and an unsupported method a 405, the order being unchanged`() {
        val customer = data.createCustomer("STANDARD")
        val product = data.createProduct("10.00", "0.100", stock = 5)
        val created = mockMvc.postOrderCreated(customer, product to 1)

        assertProblem(getOrder("${created.orderId()}/unknown"), HttpStatus.NOT_FOUND, "NOT_FOUND")
        assertProblem(
            mockMvc.delete().uri("/orders/${created.orderId()}").exchange(),
            HttpStatus.METHOD_NOT_ALLOWED,
            "METHOD_NOT_ALLOWED",
        )
        assertThat(getOrder(created.orderId()).body()).isEqualTo(created.body())
    }

    // --- Performance (no N+1) -----------------------------------------------------------------------------------

    @Test
    fun `reading an order runs the same small number of SQL statements whatever its number of lines`() {
        val customer = data.createCustomer("STANDARD")
        val products = (1..20).map { data.createProduct("10.00", "0.100", stock = 5) }
        val oneLine = mockMvc.postOrderCreated(customer, products.first() to 1).orderId()
        val twentyLines = mockMvc.postOrderCreated(customer, *products.map { it to 1 }.toTypedArray()).orderId()

        SqlStatementRecorder.clear()
        val oneLineResult = getOrder(oneLine)
        val oneLineStatements = SqlStatementRecorder.recorded()
        SqlStatementRecorder.clear()
        val twentyLinesResult = getOrder(twentyLines)
        val twentyLinesStatements = SqlStatementRecorder.recorded()

        assertThat(oneLineResult).hasStatus(HttpStatus.OK)
        assertThat(twentyLinesResult).hasStatus(HttpStatus.OK)
        assertThat(twentyLinesResult).bodyJson().extractingPath("$.lines").asArray().hasSize(20)
        assertThat(twentyLinesResult.body()).contains(
            "\"subtotal\":200.00",
            "\"customerDiscount\":0.00",
            "\"volumeDiscount\":10.00",
            "\"shippingFee\":0.00",
            "\"total\":190.00",
        )
        assertThat(oneLineStatements).isNotEmpty().hasSizeLessThanOrEqualTo(2)
        assertThat(twentyLinesStatements).hasSameSizeAs(oneLineStatements)
    }
}
