package com.carbookr.ordermanagement.order

import com.carbookr.ordermanagement.support.MutableClock
import com.carbookr.ordermanagement.support.MutableClockConfiguration
import com.carbookr.ordermanagement.support.TestData
import com.carbookr.ordermanagement.support.TestcontainersConfiguration
import com.carbookr.ordermanagement.support.assertProblem
import com.carbookr.ordermanagement.support.body
import com.carbookr.ordermanagement.support.orderId
import com.carbookr.ordermanagement.support.orderJson
import com.carbookr.ordermanagement.support.postOrder
import com.jayway.jsonpath.JsonPath
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.Arguments.arguments
import org.junit.jupiter.params.provider.MethodSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.test.web.servlet.assertj.MockMvcTester
import org.springframework.test.web.servlet.assertj.MvcTestResult
import java.math.BigDecimal
import java.sql.Timestamp
import java.time.Instant

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration::class, MutableClockConfiguration::class)
class CreateOrderApiTest {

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

    // --- Nominal creation ---------------------------------------------------------------------------------------

    @Test
    fun `creates a pending order and returns its detail with the reservation deadline`() {
        val customer = data.createCustomer("PREMIUM")
        val productA = data.createProduct("40.00", "0.500", stock = 10)
        val productB = data.createProduct("25.00", "0.300", stock = 5)

        val result = mockMvc.postOrder(orderJson(customer, productB to 1, productA to 2))

        assertThat(result).hasStatus(HttpStatus.CREATED)
        assertThat(result).bodyJson().isLenientlyEqualTo(
            """
            {
              "customer": { "id": $customer, "status": "PREMIUM" },
              "status": "PENDING",
              "shippingZone": "FRANCE",
              "lines": [
                { "productId": $productA, "quantity": 2, "unitPrice": 40.00, "unitWeightKg": 0.500, "lineAmount": 80.00 },
                { "productId": $productB, "quantity": 1, "unitPrice": 25.00, "unitWeightKg": 0.300, "lineAmount": 25.00 }
              ],
              "amount": { "subtotal": 105.00, "customerDiscount": 5.25, "volumeDiscount": 0.00, "shippingFee": 2.00, "total": 101.75 },
              "createdAt": "2026-12-15T10:00:00Z",
              "reservationExpiresAt": "2026-12-15T10:15:00Z",
              "cancellationReason": null
            }
            """,
        )
        // The nullable fields are always present, after the existing ones.
        assertThat(result.body()).endsWith("\"reservationExpiresAt\":\"2026-12-15T10:15:00Z\",\"cancellationReason\":null}")
        // Lines are returned by ascending product id, whatever the request order.
        assertThat(JsonPath.read<List<Number>>(result.body(), "$.lines[*].productId").map { it.toLong() })
            .containsExactly(productA, productB)
        assertThat(result.orderId()).isPositive()
    }

    @Test
    fun `the Location header is the absolute URL of the created order`() {
        val customer = data.createCustomer("STANDARD")
        val product = data.createProduct("10.00", "0.100", stock = 3)

        val result = mockMvc.postOrder(orderJson(customer, product to 1))

        assertThat(result.response.getHeader("Location"))
            .startsWith("http")
            .endsWith("/orders/${result.orderId()}")
    }

    @Test
    fun `amounts are JSON numbers with 2 decimals and weights with 3 decimals`() {
        val customer = data.createCustomer("VIP")
        val product = data.createProduct("200.00", "3.000", stock = 5)

        val body = mockMvc.postOrder(orderJson(customer, product to 1)).body()

        assertThat(body).contains(
            "\"unitPrice\":200.00",
            "\"unitWeightKg\":3.000",
            "\"lineAmount\":200.00",
            "\"subtotal\":200.00",
            "\"customerDiscount\":20.00",
            "\"volumeDiscount\":9.00",
            "\"shippingFee\":0.00",
            "\"total\":171.00",
        )
    }

    @Test
    fun `the creation instant comes from the injected clock and the reservation lasts exactly 15 minutes`() {
        clock.setTo(Instant.parse("2027-03-01T23:50:37Z"))
        val customer = data.createCustomer("STANDARD")
        val product = data.createProduct("10.00", "0.100", stock = 3)

        val result = mockMvc.postOrder(orderJson(customer, product to 1))

        assertThat(result).bodyJson().extractingPath("$.createdAt").isEqualTo("2027-03-01T23:50:37Z")
        assertThat(result).bodyJson().extractingPath("$.reservationExpiresAt").isEqualTo("2027-03-02T00:05:37Z")
    }

    @Test
    fun `the order is persisted exactly as returned`() {
        val customer = data.createCustomer("PREMIUM")
        val productA = data.createProduct("40.00", "0.500", stock = 10)
        val productB = data.createProduct("25.00", "0.300", stock = 5)

        val orderId = mockMvc.postOrder(orderJson(customer, productA to 2, productB to 1)).orderId()

        val row = data.orderRow(orderId)
        assertThat(row["status"]).isEqualTo("PENDING")
        assertThat(row["shipping_zone"]).isEqualTo("FRANCE")
        assertThat(row["customer_id"]).isEqualTo(customer)
        assertThat(row["customer_status"]).isEqualTo("PREMIUM")
        assertThat(row["cancellation_reason"]).isNull()
        assertThat(listOf("subtotal", "customer_discount", "volume_discount", "shipping_fee", "total").map { row[it] })
            .containsExactly(BigDecimal("105.00"), BigDecimal("5.25"), BigDecimal("0.00"), BigDecimal("2.00"), BigDecimal("101.75"))
        assertThat((row["created_at"] as Timestamp).toInstant()).isEqualTo(Instant.parse("2026-12-15T10:00:00Z"))
        assertThat((row["reservation_expires_at"] as Timestamp).toInstant()).isEqualTo(Instant.parse("2026-12-15T10:15:00Z"))
        assertThat(
            data.orderLineRows(orderId).map {
                listOf(it["product_id"], it["quantity"], it["unit_price"], it["unit_weight_kg"], it["line_amount"])
            },
        ).containsExactly(
            listOf(productA, 2, BigDecimal("40.00"), BigDecimal("0.500"), BigDecimal("80.00")),
            listOf(productB, 1, BigDecimal("25.00"), BigDecimal("0.300"), BigDecimal("25.00")),
        )
    }

    @Test
    fun `the stock of each ordered product is decremented by its quantity, other products are untouched`() {
        val customer = data.createCustomer("STANDARD")
        val productA = data.createProduct("10.00", "0.200", stock = 10)
        val productB = data.createProduct("5.00", "0.100", stock = 4)
        val untouched = data.createProduct("7.00", "0.100", stock = 6)

        val result = mockMvc.postOrder(orderJson(customer, productA to 3, productB to 1))

        assertThat(result).hasStatus(HttpStatus.CREATED)
        assertThat(listOf(productA, productB, untouched).map(data::stockOf)).containsExactly(7, 3, 6)
    }

    @Test
    fun `two identical requests create two distinct orders and reserve the stock twice`() {
        val customer = data.createCustomer("STANDARD")
        val product = data.createProduct("10.00", "0.100", stock = 10)
        val body = orderJson(customer, product to 2)

        val first = mockMvc.postOrder(body)
        val second = mockMvc.postOrder(body)

        assertThat(first).hasStatus(HttpStatus.CREATED)
        assertThat(second).hasStatus(HttpStatus.CREATED)
        assertThat(first.orderId()).isNotEqualTo(second.orderId())
        assertThat(data.orderCountOf(customer)).isEqualTo(2)
        assertThat(data.stockOf(product)).isEqualTo(10 - 2 * 2)
    }

    @Test
    fun `the customer status, prices and weights are copied at creation and never recomputed`() {
        val customer = data.createCustomer("STANDARD")
        val product = data.createProduct("20.00", "0.500", stock = 10)
        val body = orderJson(customer, product to 1)

        val first = mockMvc.postOrder(body)
        data.updateCustomerStatus(customer, "VIP")
        data.updateProduct(product, "30.00", "1.500")
        val second = mockMvc.postOrder(body)

        assertThat(first).bodyJson().extractingPath("$.customer.status").isEqualTo("STANDARD")
        assertThat(first).bodyJson().extractingPath("$.amount.total").isEqualTo(20.00)
        assertThat(second).bodyJson().extractingPath("$.customer.status").isEqualTo("VIP")
        assertThat(second.body()).contains("\"unitPrice\":30.00", "\"unitWeightKg\":1.500", "\"shippingFee\":2.00", "\"total\":29.00")
        val firstRow = data.orderRow(first.orderId())
        assertThat(firstRow["customer_status"]).isEqualTo("STANDARD")
        assertThat(firstRow["total"]).isEqualTo(BigDecimal("20.00"))
        assertThat(data.orderLineRows(first.orderId()).single()["unit_price"]).isEqualTo(BigDecimal("20.00"))
        assertThat(data.orderLineRows(first.orderId()).single()["unit_weight_kg"]).isEqualTo(BigDecimal("0.500"))
        assertThat(data.stockOf(product)).isEqualTo(8)
    }

    // --- Stock ---------------------------------------------------------------------------------------------------

    private fun assertInsufficientStock(result: MvcTestResult, productId: Long, requested: Int, available: Int) {
        assertProblem(result, HttpStatus.CONFLICT, "INSUFFICIENT_STOCK")
        assertThat(result).bodyJson().extractingPath("$.productId").asNumber().isEqualTo(productId.toInt())
        assertThat(result).bodyJson().extractingPath("$.requestedQuantity").isEqualTo(requested)
        assertThat(result).bodyJson().extractingPath("$.availableQuantity").isEqualTo(available)
    }

    @Test
    fun `an order exceeding the stock by one unit is refused and leaves the stock untouched`() {
        val customer = data.createCustomer("STANDARD")
        val product = data.createProduct("10.00", "0.100", stock = 5)

        val result = mockMvc.postOrder(orderJson(customer, product to 6))

        assertInsufficientStock(result, product, requested = 6, available = 5)
        assertThat(data.stockOf(product)).isEqualTo(5)
        assertThat(data.orderCountOf(customer)).isZero()
    }

    @Test
    fun `an exactly sufficient stock drops to zero and the next order is refused with nothing available`() {
        val customer = data.createCustomer("STANDARD")
        val product = data.createProduct("10.00", "0.100", stock = 5)

        val first = mockMvc.postOrder(orderJson(customer, product to 5))
        val second = mockMvc.postOrder(orderJson(customer, product to 1))

        assertThat(first).hasStatus(HttpStatus.CREATED)
        assertInsufficientStock(second, product, requested = 1, available = 0)
        assertThat(data.stockOf(product)).isZero()
        assertThat(data.orderCountOf(customer)).isEqualTo(1)
    }

    @Test
    fun `when lines lack stock nothing is reserved and the first short product by id is reported`() {
        val customer = data.createCustomer("STANDARD")
        val productA = data.createProduct("10.00", "0.100", stock = 10)
        val productB = data.createProduct("10.00", "0.100", stock = 3)
        val productC = data.createProduct("10.00", "0.100", stock = 7)

        val result = mockMvc.postOrder(orderJson(customer, productC to 8, productB to 4, productA to 2))

        assertInsufficientStock(result, productB, requested = 4, available = 3)
        assertThat(listOf(productA, productB, productC).map(data::stockOf)).containsExactly(10, 3, 7)
        assertThat(data.orderCountOf(customer)).isZero()
    }

    // --- Unknown references (422) --------------------------------------------------------------------------------

    @Test
    fun `an unknown customer is refused with 422 UNKNOWN_CUSTOMER`() {
        val product = data.createProduct("10.00", "0.100", stock = 10)
        val unknownCustomer = data.createCustomer("STANDARD") + 1_000_000

        val result = mockMvc.postOrder(orderJson(unknownCustomer, product to 1))

        assertProblem(result, HttpStatus.UNPROCESSABLE_CONTENT, "UNKNOWN_CUSTOMER")
        assertThat(result).bodyJson().extractingPath("$.customerId").asNumber().isEqualTo(unknownCustomer.toInt())
        assertThat(result).bodyJson().extractingPath("$.detail").asString().contains(unknownCustomer.toString())
        assertThat(data.stockOf(product)).isEqualTo(10)
    }

    @Test
    fun `an unknown product is refused with 422 UNKNOWN_PRODUCT and the valid lines are not reserved`() {
        val customer = data.createCustomer("STANDARD")
        val product = data.createProduct("10.00", "0.100", stock = 10)
        val unknownProduct = product + 1_000_000

        val result = mockMvc.postOrder(orderJson(customer, product to 2, unknownProduct to 1))

        assertProblem(result, HttpStatus.UNPROCESSABLE_CONTENT, "UNKNOWN_PRODUCT")
        assertThat(result).bodyJson().extractingPath("$.productId").asNumber().isEqualTo(unknownProduct.toInt())
        assertThat(result).bodyJson().extractingPath("$.detail").asString().contains(unknownProduct.toString())
        assertThat(data.stockOf(product)).isEqualTo(10)
        assertThat(data.orderCountOf(customer)).isZero()
    }

    @Test
    fun `an unknown customer takes precedence over an unknown product and a stock shortage`() {
        val product = data.createProduct("10.00", "0.100", stock = 1)
        val unknownCustomer = data.createCustomer("STANDARD") + 1_000_000

        val result = mockMvc.postOrder(orderJson(unknownCustomer, product to 5, product + 1_000_000 to 1))

        assertProblem(result, HttpStatus.UNPROCESSABLE_CONTENT, "UNKNOWN_CUSTOMER")
    }

    @Test
    fun `an unknown product takes precedence over a stock shortage on another line`() {
        val customer = data.createCustomer("STANDARD")
        val product = data.createProduct("10.00", "0.100", stock = 1)

        val result = mockMvc.postOrder(orderJson(customer, product to 5, product + 1_000_000 to 1))

        assertProblem(result, HttpStatus.UNPROCESSABLE_CONTENT, "UNKNOWN_PRODUCT")
        assertThat(data.stockOf(product)).isEqualTo(1)
    }

    // --- Validation (400) --------------------------------------------------------------------------------------------

    private fun assertValidationError(result: MvcTestResult, field: String) {
        assertProblem(result, HttpStatus.BAD_REQUEST, "VALIDATION_ERROR")
        assertThat(JsonPath.read<List<String>>(result.body(), "$.errors[*].field")).contains(field)
        assertThat(JsonPath.read<List<String>>(result.body(), "$.errors[*].message")).allSatisfy { assertThat(it).isNotBlank() }
        assertThat(result).bodyJson().extractingPath("$.detail").asString().contains(field)
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidBodies")
    fun `an invalid request is refused with 400 VALIDATION_ERROR naming the field, without any reservation`(
        case: String,
        template: String,
        field: String,
    ) {
        val customer = data.createCustomer("STANDARD")
        val product = data.createProduct("10.00", "0.100", stock = 10)

        val result = mockMvc.postOrder(template.replace("{K}", "$customer").replace("{A}", "$product"))

        assertValidationError(result, field)
        assertThat(data.stockOf(product)).isEqualTo(10)
        assertThat(data.orderCountOf(customer)).isZero()
    }

    /** Lines are given as (product index, quantity); the duplicated products are given by index. */
    @ParameterizedTest(name = "{0}")
    @MethodSource("duplicateProducts")
    fun `a product appearing more than once is refused, the detail names it, nothing is created nor reserved`(
        case: String,
        lines: List<Pair<Int, Int>>,
        duplicated: List<Int>,
    ) {
        val customer = data.createCustomer("STANDARD")
        val products = List(3) { data.createProduct("10.00", "0.100", stock = 10) }

        val result = mockMvc.postOrder(orderJson(customer, *lines.map { (index, quantity) -> products[index] to quantity }.toTypedArray()))

        assertValidationError(result, "lines")
        assertThat(result).bodyJson().extractingPath("$.detail").asString()
            .contains(duplicated.map { "${products[it]}" })
        assertThat(data.orderCountOf(customer)).isZero()
        assertThat(products.map(data::stockOf)).containsOnly(10)
    }

    @Test
    fun `the database refuses a second line for the same product in the same order`() {
        val customer = data.createCustomer("STANDARD")
        val product = data.createProduct("10.00", "0.100", stock = 10)
        val orderId = mockMvc.postOrder(orderJson(customer, product to 1)).orderId()

        assertThatThrownBy {
            jdbc.sql(
                """
                INSERT INTO order_line (order_id, product_id, quantity, unit_price, unit_weight_kg, line_amount)
                VALUES (:orderId, :productId, 2, 10.00, 0.100, 20.00)
                """,
            ).param("orderId", orderId).param("productId", product).update()
        }
            .isInstanceOf(DataIntegrityViolationException::class.java)
            .hasMessageContaining("uq_order_line_order_id_product_id")
        assertThat(data.orderLineRows(orderId)).hasSize(1)
    }

    @Test
    fun `a malformed JSON body is refused with 400 VALIDATION_ERROR`() {
        val result = mockMvc.postOrder("""{"customerId": 1, "lines": [""")

        assertProblem(result, HttpStatus.BAD_REQUEST, "VALIDATION_ERROR")
        assertThat(result).bodyJson().extractingPath("$.errors").asArray().isNotNull()
    }

    @Test
    fun `every invalid field is reported at once`() {
        val result = mockMvc.postOrder("""{"lines":[{"productId":0,"quantity":0}]}""")

        assertThat(JsonPath.read<List<String>>(result.body(), "$.errors[*].field"))
            .containsExactlyInAnyOrder("customerId", "shippingZone", "lines[0].productId", "lines[0].quantity")
    }

    @Test
    fun `an invalid request takes precedence over an unknown customer`() {
        val unknownCustomer = data.createCustomer("STANDARD") + 1_000_000

        val result = mockMvc.postOrder("""{"customerId":$unknownCustomer,"shippingZone":"FRANCE","lines":[]}""")

        assertValidationError(result, "lines")
    }

    @Test
    fun `an invalid request takes precedence over an unknown product`() {
        val customer = data.createCustomer("STANDARD")
        val product = data.createProduct("10.00", "0.100", stock = 1)

        val result = mockMvc.postOrder(orderJson(customer, product to 0, product + 1_000_000 to 1))

        assertValidationError(result, "lines[0].quantity")
        assertThat(data.stockOf(product)).isEqualTo(1)
    }

    companion object {

        private const val LINE = """{"productId":{A},"quantity":1}"""

        @JvmStatic
        fun duplicateProducts(): List<Arguments> = listOf(
            arguments("adjacent duplicate (A, A)", listOf(0 to 1, 0 to 2), listOf(0)),
            arguments("non adjacent duplicate (A, B, A)", listOf(0 to 1, 1 to 1, 0 to 1), listOf(0)),
            arguments("two products each twice (A, B, A, B)", listOf(0 to 1, 1 to 1, 0 to 1, 1 to 1), listOf(0, 1)),
            arguments("same product three times (A, A, A)", listOf(0 to 1, 0 to 1, 0 to 1), listOf(0)),
            arguments("duplicate with different quantities (A x2, B, A x5)", listOf(0 to 2, 1 to 1, 0 to 5), listOf(0)),
        )

        @JvmStatic
        @Suppress("ktlint:standard:argument-list-wrapping", "ktlint:standard:max-line-length")
        fun invalidBodies(): List<Arguments> = listOf(
            arguments("no line", """{"customerId":{K},"shippingZone":"FRANCE","lines":[]}""", "lines"),
            arguments("lines absent", """{"customerId":{K},"shippingZone":"FRANCE"}""", "lines"),
            arguments("lines null", """{"customerId":{K},"shippingZone":"FRANCE","lines":null}""", "lines"),
            arguments("quantity 0", """{"customerId":{K},"shippingZone":"FRANCE","lines":[{"productId":{A},"quantity":0}]}""", "lines[0].quantity"),
            arguments("quantity -1", """{"customerId":{K},"shippingZone":"FRANCE","lines":[{"productId":{A},"quantity":-1}]}""", "lines[0].quantity"),
            arguments("quantity absent", """{"customerId":{K},"shippingZone":"FRANCE","lines":[{"productId":{A}}]}""", "lines[0].quantity"),
            arguments("quantity not a number", """{"customerId":{K},"shippingZone":"FRANCE","lines":[{"productId":{A},"quantity":"abc"}]}""", "lines[0].quantity"),
            arguments("quantity decimal", """{"customerId":{K},"shippingZone":"FRANCE","lines":[{"productId":{A},"quantity":1.5}]}""", "lines[0].quantity"),
            arguments("quantity as a string", """{"customerId":{K},"shippingZone":"FRANCE","lines":[{"productId":{A},"quantity":"2"}]}""", "lines[0].quantity"),
            arguments("null line", """{"customerId":{K},"shippingZone":"FRANCE","lines":[null]}""", "lines[0]"),
            arguments("customerId as a string", """{"customerId":"{K}","shippingZone":"FRANCE","lines":[$LINE]}""", "customerId"),
            arguments("productId absent", """{"customerId":{K},"shippingZone":"FRANCE","lines":[{"quantity":1}]}""", "lines[0].productId"),
            arguments("productId negative", """{"customerId":{K},"shippingZone":"FRANCE","lines":[{"productId":-3,"quantity":1}]}""", "lines[0].productId"),
            arguments("productId 0", """{"customerId":{K},"shippingZone":"FRANCE","lines":[{"productId":0,"quantity":1}]}""", "lines[0].productId"),
            arguments("customerId absent", """{"shippingZone":"FRANCE","lines":[$LINE]}""", "customerId"),
            arguments("customerId null", """{"customerId":null,"shippingZone":"FRANCE","lines":[$LINE]}""", "customerId"),
            arguments("customerId negative", """{"customerId":-3,"shippingZone":"FRANCE","lines":[$LINE]}""", "customerId"),
            arguments("customerId 0", """{"customerId":0,"shippingZone":"FRANCE","lines":[$LINE]}""", "customerId"),
            arguments("customerId decimal", """{"customerId":1.5,"shippingZone":"FRANCE","lines":[$LINE]}""", "customerId"),
            arguments("customerId not a number", """{"customerId":"abc","shippingZone":"FRANCE","lines":[$LINE]}""", "customerId"),
            arguments("zone absent", """{"customerId":{K},"lines":[$LINE]}""", "shippingZone"),
            arguments("zone null", """{"customerId":{K},"shippingZone":null,"lines":[$LINE]}""", "shippingZone"),
            arguments("zone unknown", """{"customerId":{K},"shippingZone":"MARS","lines":[$LINE]}""", "shippingZone"),
            arguments("zone empty", """{"customerId":{K},"shippingZone":"","lines":[$LINE]}""", "shippingZone"),
            arguments("zone lower case", """{"customerId":{K},"shippingZone":"france","lines":[$LINE]}""", "shippingZone"),
        )
    }
}
