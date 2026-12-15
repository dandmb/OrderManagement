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
import org.junit.jupiter.api.extension.ExtendWith
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.system.CapturedOutput
import org.springframework.boot.test.system.OutputCaptureExtension
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.test.web.servlet.assertj.MockMvcTester
import org.springframework.test.web.servlet.assertj.MvcTestResult
import java.time.Instant

@SpringBootTest(
    properties = [
        "spring.jpa.properties.hibernate.session_factory.statement_inspector=com.carbookr.ordermanagement.support.SqlStatementRecorder",
        // Any pagination applied in memory after a collection fetch fails instead of only logging HHH90003004.
        "spring.jpa.properties.hibernate.query.fail_on_pagination_over_collection_fetch=true",
    ],
)
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension::class)
@Import(TestcontainersConfiguration::class, MutableClockConfiguration::class)
class CustomerOrdersApiTest {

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

    private fun postOrder(customerId: Long, vararg lines: Pair<Long, Int>): MvcTestResult {
        val body = """{"customerId":$customerId,"shippingZone":"FRANCE","lines":[${
            lines.joinToString(",") { (productId, quantity) -> """{"productId":$productId,"quantity":$quantity}""" }
        }]}"""
        val result = mockMvc.post().uri("/orders").contentType(MediaType.APPLICATION_JSON).content(body).exchange()
        assertThat(result).hasStatus(HttpStatus.CREATED)
        return result
    }

    private fun postOrderAt(instant: String, customerId: Long, vararg lines: Pair<Long, Int>): Long {
        clock.setTo(Instant.parse(instant))
        return postOrder(customerId, *lines).orderId()
    }

    private fun listOrders(customerId: Any, query: String = ""): MvcTestResult =
        mockMvc.get().uri("/customers/$customerId/orders$query").exchange()

    private fun MvcTestResult.body(): String = response.contentAsString

    private fun MvcTestResult.orderId(): Long = JsonPath.read<Number>(body(), "$.id").toLong()

    private fun MvcTestResult.contentIds(): List<Long> =
        JsonPath.read<List<Number>>(body(), "$.content[*].id").map { it.toLong() }

    private fun MvcTestResult.contentTotals(): List<String> =
        JsonPath.read<List<Number>>(body(), "$.content[*].amount.total").map { it.toString() }

    private fun assertPage(result: MvcTestResult, page: Int, size: Int, totalElements: Int, totalPages: Int) {
        assertThat(result).hasStatus(HttpStatus.OK)
        assertThat(result).hasContentTypeCompatibleWith(MediaType.APPLICATION_JSON)
        assertThat(result).bodyJson().extractingPath("$.page").isEqualTo(page)
        assertThat(result).bodyJson().extractingPath("$.size").isEqualTo(size)
        assertThat(result).bodyJson().extractingPath("$.totalElements").isEqualTo(totalElements)
        assertThat(result).bodyJson().extractingPath("$.totalPages").isEqualTo(totalPages)
    }

    // --- Order and isolation -----------------------------------------------------------------------------------

    @Test
    fun `orders are listed most recent first, only those of the customer, across pages`() {
        val customerK = data.createCustomer("STANDARD")
        val customerL = data.createCustomer("PREMIUM")
        val product = data.createProduct("40.00", "0.500", stock = 20)
        val o1 = postOrderAt("2026-12-15T10:10:00Z", customerK, product to 1)
        val o2 = postOrderAt("2026-12-15T10:00:00Z", customerK, product to 2)
        val o3 = postOrderAt("2026-12-15T10:05:00Z", customerK, product to 3)
        val oL = postOrderAt("2026-12-15T10:07:00Z", customerL, product to 1)

        val all = listOrders(customerK)
        val firstPage = listOrders(customerK, "?size=2")
        val secondPage = listOrders(customerK, "?size=2&page=1")
        val ofL = listOrders(customerL)

        assertPage(all, page = 0, size = 20, totalElements = 3, totalPages = 1)
        assertThat(all.contentIds()).containsExactly(o1, o3, o2)
        assertThat(all.contentTotals()).containsExactly("40.0", "116.0", "80.0")
        assertThat(JsonPath.read<List<String>>(all.body(), "$.content[*].reservationExpiresAt"))
            .containsExactly("2026-12-15T10:25:00Z", "2026-12-15T10:20:00Z", "2026-12-15T10:15:00Z")
        assertPage(firstPage, page = 0, size = 2, totalElements = 3, totalPages = 2)
        assertThat(firstPage.contentIds()).containsExactly(o1, o3)
        assertPage(secondPage, page = 1, size = 2, totalElements = 3, totalPages = 2)
        assertThat(secondPage.contentIds()).containsExactly(o2)
        assertPage(ofL, page = 0, size = 20, totalElements = 1, totalPages = 1)
        assertThat(ofL.contentIds()).containsExactly(oL)
        assertThat(ofL.body()).contains("\"status\":\"PREMIUM\"", "\"total\":38.00")
    }

    @Test
    fun `orders created at the same instant are ordered by descending id, without duplicate across a page boundary`() {
        val customer = data.createCustomer("STANDARD")
        val product = data.createProduct("10.00", "0.100", stock = 10)
        val oa = postOrderAt("2026-12-15T10:00:00.000000Z", customer, product to 1)
        val ob = postOrderAt("2026-12-15T10:00:00.000000Z", customer, product to 1)
        val oc = postOrderAt("2026-12-15T10:00:00.000001Z", customer, product to 1)
        val od = postOrderAt("2026-12-15T09:59:59.999999Z", customer, product to 1)

        val firstPage = listOrders(customer, "?size=2")
        val secondPage = listOrders(customer, "?size=2&page=1")

        assertPage(firstPage, page = 0, size = 2, totalElements = 4, totalPages = 2)
        assertThat(firstPage.contentIds()).containsExactly(oc, ob)
        assertPage(secondPage, page = 1, size = 2, totalElements = 4, totalPages = 2)
        assertThat(secondPage.contentIds()).containsExactly(oa, od)
        assertThat(listOrders(customer).body()).isEqualTo(listOrders(customer).body())
        assertThat(listOrders(customer).contentIds()).containsExactly(oc, ob, oa, od)
    }

    @Test
    fun `a known customer without order gets an empty page, not a 404`() {
        val customerK = data.createCustomer("STANDARD")
        val customerL = data.createCustomer("STANDARD")
        val product = data.createProduct("10.00", "0.100", stock = 10)
        postOrder(customerL, product to 1)

        val result = listOrders(customerK)

        assertThat(result).hasStatus(HttpStatus.OK)
        assertThat(result).bodyJson()
            .isStrictlyEqualTo("""{ "content": [], "page": 0, "size": 20, "totalElements": 0, "totalPages": 0 }""")
    }

    @Test
    fun `each listed order has exactly the body of GET orders by id`() {
        clock.setTo(Instant.parse("2026-12-15T10:00:00.123456789Z"))
        val customer = data.createCustomer("PREMIUM")
        val productA = data.createProduct("40.00", "0.500", stock = 10)
        val productB = data.createProduct("25.00", "0.300", stock = 5)
        val created = postOrder(customer, productB to 1, productA to 2)
        val single = mockMvc.get().uri(checkNotNull(created.response.getHeader("Location"))).exchange()

        val result = listOrders(customer)

        assertPage(result, page = 0, size = 20, totalElements = 1, totalPages = 1)
        assertThat(result.body()).isEqualTo("""{"content":[${single.body()}],"page":0,"size":20,"totalElements":1,"totalPages":1}""")
        assertThat(single.body()).isEqualTo(created.body())
        assertThat(result.body()).contains(
            "\"customer\":{\"id\":$customer,\"status\":\"PREMIUM\"}",
            "\"total\":101.75",
            "\"createdAt\":\"2026-12-15T10:00:00.123456Z\"",
        )
    }

    // --- Input sources --------------------------------------------------------------------------------------------

    @Test
    fun `the customer id comes only from the path, an id query parameter is ignored`() {
        val customerK = data.createCustomer("STANDARD")
        val customerL = data.createCustomer("STANDARD")
        val product = data.createProduct("10.00", "0.100", stock = 10)
        val oK = postOrder(customerK, product to 1).orderId()
        postOrder(customerL, product to 1)

        val ofK = listOrders(customerK, "?id=$customerL")
        val unknown = listOrders(customerK + 1_000_000, "?id=$customerL")

        assertPage(ofK, page = 0, size = 20, totalElements = 1, totalPages = 1)
        assertThat(ofK.contentIds()).containsExactly(oK)
        assertProblem(unknown, HttpStatus.NOT_FOUND, "CUSTOMER_NOT_FOUND")
        assertThat(JsonPath.read<Number>(unknown.body(), "$.customerId").toLong()).isEqualTo(customerK + 1_000_000)
    }

    @Test
    fun `page and size come only from the query parameters, headers of the same name are ignored`() {
        val customerK = data.createCustomer("STANDARD")
        val customerL = data.createCustomer("STANDARD")
        val product = data.createProduct("10.00", "0.100", stock = 10)
        val older = postOrderAt("2026-12-15T10:00:00Z", customerK, product to 1)
        val newer = postOrderAt("2026-12-15T10:01:00Z", customerK, product to 1)

        for ((pageHeader, sizeHeader) in listOf("1" to "1", "0" to "0", "-1" to "abc")) {
            val result = mockMvc.get().uri("/customers/$customerK/orders")
                .header("Page", pageHeader).header("Size", sizeHeader).header("Id", "$customerL").exchange()

            assertPage(result, page = 0, size = 20, totalElements = 2, totalPages = 1)
            assertThat(result.contentIds()).containsExactly(newer, older)
        }
    }

    @Test
    fun `an unknown query parameter such as sort is ignored, the order stays fixed`() {
        val customer = data.createCustomer("STANDARD")
        val product = data.createProduct("10.00", "0.100", stock = 10)
        val older = postOrderAt("2026-12-15T10:00:00Z", customer, product to 1)
        val newer = postOrderAt("2026-12-15T10:01:00Z", customer, product to 1)

        for (sort in listOf("foo", "createdAt,asc", "id")) {
            val result = listOrders(customer, "?sort=$sort")

            assertPage(result, page = 0, size = 20, totalElements = 2, totalPages = 1)
            assertThat(result.contentIds()).containsExactly(newer, older)
        }
    }

    // --- Pagination ---------------------------------------------------------------------------------------------

    /** 21 orders one minute apart, from 10:00 to 10:20; returns their ids from the oldest to the most recent. */
    private fun createTwentyOneOrders(customer: Long): List<Long> {
        val product = data.createProduct("10.00", "0.100", stock = 100)
        return (0..20).map { minute -> postOrderAt("2026-12-15T10:%02d:00Z".format(minute), customer, product to 1) }
    }

    @Test
    fun `by default a page holds 20 orders and the next page the remaining one`() {
        val customer = data.createCustomer("STANDARD")
        val ids = createTwentyOneOrders(customer)

        val firstPage = listOrders(customer)
        val secondPage = listOrders(customer, "?page=1")

        assertPage(firstPage, page = 0, size = 20, totalElements = 21, totalPages = 2)
        assertThat(firstPage.contentIds()).containsExactlyElementsOf(ids.reversed().take(20))
        assertPage(secondPage, page = 1, size = 20, totalElements = 21, totalPages = 2)
        assertThat(secondPage.contentIds()).containsExactly(ids.first())
        assertThat(firstPage.contentTotals() + secondPage.contentTotals()).hasSize(21).containsOnly("10.0")
    }

    @Test
    fun `valid page bounds return the requested page and size, possibly with an empty content`() {
        val customer = data.createCustomer("STANDARD")
        val ids = createTwentyOneOrders(customer)

        val mostRecent = listOrders(customer, "?size=1")
        assertPage(mostRecent, page = 0, size = 1, totalElements = 21, totalPages = 21)
        assertThat(mostRecent.contentIds()).containsExactly(ids.last())

        val oldest = listOrders(customer, "?size=1&page=20")
        assertPage(oldest, page = 20, size = 1, totalElements = 21, totalPages = 21)
        assertThat(oldest.contentIds()).containsExactly(ids.first())

        val firstEmpty = listOrders(customer, "?size=1&page=21")
        assertPage(firstEmpty, page = 21, size = 1, totalElements = 21, totalPages = 21)
        assertThat(firstEmpty.contentIds()).isEmpty()

        for (size in listOf(21, 100)) {
            val whole = listOrders(customer, "?size=$size")
            assertPage(whole, page = 0, size = size, totalElements = 21, totalPages = 1)
            assertThat(whole.contentIds()).containsExactlyElementsOf(ids.reversed())
        }

        val beyond = listOrders(customer, "?page=2")
        assertPage(beyond, page = 2, size = 20, totalElements = 21, totalPages = 2)
        assertThat(beyond.contentIds()).isEmpty()

        val farBeyond = listOrders(customer, "?page=${Int.MAX_VALUE}&size=100")
        assertPage(farBeyond, page = Int.MAX_VALUE, size = 100, totalElements = 21, totalPages = 1)
        assertThat(farBeyond.contentIds()).isEmpty()
    }

    @Test
    fun `an empty page or size parameter takes its default value`() {
        val customer = data.createCustomer("STANDARD")
        val ids = createTwentyOneOrders(customer)

        val result = listOrders(customer, "?page=&size=")

        assertPage(result, page = 0, size = 20, totalElements = 21, totalPages = 2)
        assertThat(result.contentIds()).containsExactlyElementsOf(ids.reversed().take(20))
    }

    // --- Errors ---------------------------------------------------------------------------------------------------

    private fun assertProblem(result: MvcTestResult, status: HttpStatus, code: String) {
        assertThat(result).hasStatus(status)
        assertThat(result).hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
        assertThat(result).bodyJson().extractingPath("$.status").isEqualTo(status.value())
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo(code)
        assertThat(result).bodyJson().extractingPath("$.title").asString().isNotBlank()
        assertThat(result).bodyJson().extractingPath("$.detail").asString().isNotBlank()
        assertThat(result.body()).doesNotContain("Exception", "com.carbookr", "org.springframework", "java.lang", "SQL", "trace")
    }

    private fun MvcTestResult.errors(): List<Pair<String, String>> =
        JsonPath.read<List<Map<String, String>>>(body(), "$.errors[*]").map { it.getValue("field") to it.getValue("message") }

    @Test
    fun `an unknown customer is a 404 CUSTOMER_NOT_FOUND naming the customer, whatever the page`() {
        val customer = data.createCustomer("STANDARD")
        val product = data.createProduct("10.00", "0.100", stock = 5)
        postOrder(customer, product to 1)

        for (unknownId in listOf(Long.MAX_VALUE, customer + 1_000_000)) {
            for (query in listOf("", "?page=0&size=5", "?page=3")) {
                val result = listOrders(unknownId, query)

                assertProblem(result, HttpStatus.NOT_FOUND, "CUSTOMER_NOT_FOUND")
                assertThat(JsonPath.read<Number>(result.body(), "$.customerId").toLong()).isEqualTo(unknownId)
                assertThat(result).bodyJson().extractingPath("$.detail").asString().contains("$unknownId")
            }
        }
        assertThat(data.orderCountOf(customer)).isEqualTo(1)
    }

    @ParameterizedTest(name = "?{0}")
    @CsvSource(
        delimiter = '|',
        value = [
            "page=-1               | page | must be greater than or equal to 0",
            "page=abc              | page | must be an integer",
            "page=1.5              | page | must be an integer",
            "page=2147483648       | page | must be an integer",
            "size=0                | size | must be between 1 and 100",
            "size=-1               | size | must be between 1 and 100",
            "size=101              | size | must be between 1 and 100",
            "size=abc              | size | must be an integer",
            "size=2147483648       | size | must be an integer",
        ],
    )
    fun `an invalid page parameter is a 400 VALIDATION_ERROR on that field, in English whatever the locale`(
        query: String,
        field: String,
        message: String,
    ) {
        val customer = data.createCustomer("STANDARD")

        val result = mockMvc.get().uri("/customers/$customer/orders?$query").header(HttpHeaders.ACCEPT_LANGUAGE, "fr-FR").exchange()

        assertProblem(result, HttpStatus.BAD_REQUEST, "VALIDATION_ERROR")
        assertThat(result.errors()).containsExactly(field to message)
        assertThat(result).bodyJson().extractingPath("$.detail").asString().contains(field)
    }

    @Test
    fun `every invalid parameter is listed, whether out of bounds or not a number`() {
        val customer = data.createCustomer("STANDARD")

        assertThat(listOrders(customer, "?page=-1&size=0").errors()).containsExactly(
            "page" to "must be greater than or equal to 0",
            "size" to "must be between 1 and 100",
        )
        assertThat(listOrders(customer, "?page=abc&size=101").errors()).containsExactly(
            "page" to "must be an integer",
            "size" to "must be between 1 and 100",
        )
        assertThat(listOrders("abc", "?page=-1&size=0").errors()).containsExactly(
            "id" to "must be an integer",
            "page" to "must be greater than or equal to 0",
            "size" to "must be between 1 and 100",
        )
        assertThat(listOrders(0, "?page=abc&size=101").errors()).containsExactly(
            "id" to "must be greater than 0",
            "page" to "must be an integer",
            "size" to "must be between 1 and 100",
        )
    }

    @ParameterizedTest(name = "/customers/{0}/orders")
    @CsvSource(
        "abc, must be an integer",
        "1.5, must be an integer",
        "1e3, must be an integer",
        "9223372036854775808, must be an integer",
        "0, must be greater than 0",
        "-1, must be greater than 0",
    )
    fun `an invalid customer id is a 400 VALIDATION_ERROR on the field id`(id: String, message: String) {
        val result = listOrders(id)

        assertProblem(result, HttpStatus.BAD_REQUEST, "VALIDATION_ERROR")
        assertThat(result.errors()).containsExactly("id" to message)
    }

    @Test
    fun `an invalid url id comes before invalid parameters, which come before an unknown customer`() {
        val customer = data.createCustomer("STANDARD")

        val unknownCustomer = listOrders(customer + 1_000_000, "?size=0")
        assertProblem(unknownCustomer, HttpStatus.BAD_REQUEST, "VALIDATION_ERROR")
        assertThat(unknownCustomer.errors()).containsExactly("size" to "must be between 1 and 100")

        val invalidId = listOrders("abc", "?size=0")
        assertProblem(invalidId, HttpStatus.BAD_REQUEST, "VALIDATION_ERROR")
        assertThat(invalidId.errors().map { it.first }).contains("id")
    }

    @Test
    fun `POST on the list is a 405 METHOD_NOT_ALLOWED and creates no order`() {
        val customer = data.createCustomer("STANDARD")
        val product = data.createProduct("10.00", "0.100", stock = 5)
        val body = """{"customerId":$customer,"shippingZone":"FRANCE","lines":[{"productId":$product,"quantity":1}]}"""

        val result = mockMvc.post().uri("/customers/$customer/orders").contentType(MediaType.APPLICATION_JSON).content(body).exchange()

        assertProblem(result, HttpStatus.METHOD_NOT_ALLOWED, "METHOD_NOT_ALLOWED")
        assertThat(data.orderCountOf(customer)).isZero()
        assertThat(data.stockOf(product)).isEqualTo(5)
    }

    // --- Performance (no N+1, pagination in the database) --------------------------------------------------------

    @Test
    fun `listing runs the same small number of SQL statements whatever the page size and the number of lines`(
        output: CapturedOutput,
    ) {
        val p1 = data.createProduct("10.00", "0.100", stock = 100)
        val p2 = data.createProduct("10.00", "0.100", stock = 100)
        val p3 = data.createProduct("10.00", "0.100", stock = 100)
        val customerK = data.createCustomer("STANDARD")
        val customerL = data.createCustomer("STANDARD")
        postOrder(customerK, p1 to 1)
        repeat(12) { postOrder(customerL, p1 to 1, p2 to 1, p3 to 1) }

        SqlStatementRecorder.clear()
        val ofK = listOrders(customerK)
        val statementsOfK = SqlStatementRecorder.recorded()
        SqlStatementRecorder.clear()
        val ofL = listOrders(customerL, "?size=10")
        val statementsOfL = SqlStatementRecorder.recorded()

        assertPage(ofK, page = 0, size = 20, totalElements = 1, totalPages = 1)
        assertThat(JsonPath.read<List<Any>>(ofK.body(), "$.content[0].lines")).hasSize(1)
        assertThat(ofK.contentTotals()).containsExactly("10.0")
        assertPage(ofL, page = 0, size = 10, totalElements = 12, totalPages = 2)
        assertThat(JsonPath.read<List<List<Any>>>(ofL.body(), "$.content[*].lines")).hasSize(10).allSatisfy {
            assertThat(it).hasSize(3)
        }
        assertThat(ofL.contentTotals()).hasSize(10).containsOnly("30.0")
        assertThat(statementsOfK).isNotEmpty().hasSizeLessThanOrEqualTo(4)
        assertThat(statementsOfL).hasSameSizeAs(statementsOfK)
        // The page is selected by the database (LIMIT / OFFSET), not cut in memory after a collection fetch.
        assertThat(statementsOfL).anySatisfy { assertThat(it).containsIgnoringCase("fetch first") }
        assertThat(output.out).doesNotContain("HHH90003004", "applying in memory")
    }
}
