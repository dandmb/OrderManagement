package com.carbookr.ordermanagement.acceptance

import com.carbookr.ordermanagement.support.MutableClock
import com.carbookr.ordermanagement.support.MutableClockConfiguration
import com.carbookr.ordermanagement.support.TestData
import com.carbookr.ordermanagement.support.TestcontainersConfiguration
import com.jayway.jsonpath.JsonPath
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.http.MediaType
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import java.math.BigDecimal
import java.sql.Timestamp
import java.time.Instant
import java.time.OffsetDateTime
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors

/**
 * Acceptance tests of CTT-9 (POST /orders), derived only from docs/stories/CTT-9-creation-commande.md
 * and docs/decisions.md. Black box: HTTP only; fixtures and read-backs go through the database.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration::class, MutableClockConfiguration::class)
class Ctt9CreateOrderAcceptanceTest {

    @Autowired private lateinit var mockMvc: MockMvc
    @Autowired private lateinit var jdbc: JdbcClient
    @Autowired private lateinit var clock: MutableClock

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

    // ---------- helpers ----------

    private fun line(productId: Long, quantity: Int) = """{"productId":$productId,"quantity":$quantity}"""

    private fun body(customerId: Long, zone: String = "FRANCE", vararg lines: String) =
        """{"customerId":$customerId,"shippingZone":"$zone","lines":[${lines.joinToString(",")}]}"""

    private fun postOrder(json: String): MockHttpServletResponse =
        mockMvc.perform(post("/orders").contentType(MediaType.APPLICATION_JSON).content(json)).andReturn().response

    private fun String.num(path: String): String = JsonPath.read<Any>(this, path).let { it.toString() }
    private fun String.str(path: String): String = JsonPath.read<String>(this, path)
    private fun MockHttpServletResponse.text(): String = contentAsString

    /** Raw JSON token of a field, e.g. `"total":171.00` -> `171.00`. */
    private fun rawToken(json: String, field: String): String =
        Regex("\"$field\":\\s*(-?[0-9.]+)").find(json)?.groupValues?.get(1) ?: error("field $field not found in $json")

    private fun assertAmount(json: String, st: String, rc: String, rv: String, port: String, total: String) {
        assertThat(rawToken(json, "subtotal")).describedAs("subtotal").isEqualTo(st)
        assertThat(rawToken(json, "customerDiscount")).describedAs("customerDiscount").isEqualTo(rc)
        assertThat(rawToken(json, "volumeDiscount")).describedAs("volumeDiscount").isEqualTo(rv)
        assertThat(rawToken(json, "shippingFee")).describedAs("shippingFee").isEqualTo(port)
        assertThat(rawToken(json, "total")).describedAs("total").isEqualTo(total)
    }

    private fun assertProblem(r: MockHttpServletResponse, status: Int, code: String) {
        assertThat(r.status).describedAs("HTTP status, body=${r.text()}").isEqualTo(status)
        assertThat(r.contentType).startsWith("application/problem+json")
        assertThat(r.text().str("$.code")).isEqualTo(code)
        assertThat(r.getHeader("Location")).isNull()
    }

    private fun lineJson(json: String, productId: Long): Map<String, Any> =
        JsonPath.read<List<Map<String, Any>>>(json, "$.lines[?(@.productId == $productId)]").single()

    private fun toInstant(v: Any?): Instant = when (v) {
        is Timestamp -> v.toInstant()
        is OffsetDateTime -> v.toInstant()
        is Instant -> v
        else -> error("unexpected date type ${v?.javaClass}")
    }

    private fun bd(v: Any?) = v as BigDecimal

    private fun countOrders(vararg customers: Long) = customers.sumOf { data.orderCountOf(it) }

    // ---------- 4.1 nominal ----------

    @Test
    fun `CA1 creation nominale 201 corps conforme`() {
        val k = data.createCustomer("PREMIUM")
        val a = data.createProduct("40.00", "0.500", 10)
        val b = data.createProduct("25.00", "0.300", 5)

        val r = postOrder(body(k, "FRANCE", line(a, 2), line(b, 1)))

        assertThat(r.status).isEqualTo(201)
        val j = r.text()
        assertThat(JsonPath.read<Number>(j, "$.id").toLong()).isGreaterThan(0)
        assertThat(j.str("$.status")).isEqualTo("PENDING")
        assertThat(j.str("$.shippingZone")).isEqualTo("FRANCE")
        assertThat(JsonPath.read<Number>(j, "$.customer.id").toLong()).isEqualTo(k)
        assertThat(j.str("$.customer.status")).isEqualTo("PREMIUM")
        val la = lineJson(j, a)
        assertThat(la["quantity"]).isEqualTo(2)
        assertThat(BigDecimal(la["unitPrice"].toString())).isEqualByComparingTo("40.00")
        assertThat(BigDecimal(la["unitWeightKg"].toString())).isEqualByComparingTo("0.500")
        assertThat(BigDecimal(la["lineAmount"].toString())).isEqualByComparingTo("80.00")
        val lb = lineJson(j, b)
        assertThat(lb["quantity"]).isEqualTo(1)
        assertThat(BigDecimal(lb["lineAmount"].toString())).isEqualByComparingTo("25.00")
        assertAmount(j, "105.00", "5.25", "0.00", "2.00", "101.75")
        assertThat(j.str("$.createdAt")).isEqualTo("2026-12-15T10:00:00Z")
        assertThat(j.str("$.reservationExpiresAt")).isEqualTo("2026-12-15T10:15:00Z")
        // lines by productId ascending (C10)
        assertThat(JsonPath.read<List<Number>>(j, "$.lines[*].productId").map { it.toLong() }).containsExactly(a, b)
    }

    @Test
    fun `CA2 Location, persistance identique et identifiants distincts`() {
        val k = data.createCustomer("PREMIUM")
        val a = data.createProduct("40.00", "0.500", 10)
        val b = data.createProduct("25.00", "0.300", 5)
        val json = body(k, "FRANCE", line(a, 2), line(b, 1))

        val r1 = postOrder(json)
        val r2 = postOrder(json)

        assertThat(r1.status).isEqualTo(201)
        assertThat(r2.status).isEqualTo(201)
        val ids = listOf(r1, r2).map { r ->
            val id = JsonPath.read<Number>(r.text(), "$.id").toLong()
            assertThat(r.getHeader("Location")).isNotNull().endsWith("/orders/$id")
            assertThat(r.getHeader("Location")).startsWith("http")
            val row = data.orderRow(id)
            assertThat(row["status"]).isEqualTo("PENDING")
            assertThat(row["shipping_zone"]).isEqualTo("FRANCE")
            assertThat(row["customer_status"]).isEqualTo("PREMIUM")
            assertThat(bd(row["subtotal"])).isEqualByComparingTo("105.00")
            assertThat(bd(row["customer_discount"])).isEqualByComparingTo("5.25")
            assertThat(bd(row["volume_discount"])).isEqualByComparingTo("0.00")
            assertThat(bd(row["shipping_fee"])).isEqualByComparingTo("2.00")
            assertThat(bd(row["total"])).isEqualByComparingTo("101.75")
            assertThat(toInstant(row["created_at"])).isEqualTo(Instant.parse(r.text().str("$.createdAt")))
            assertThat(toInstant(row["reservation_expires_at"])).isEqualTo(Instant.parse(r.text().str("$.reservationExpiresAt")))
            val lines = data.orderLineRows(id)
            assertThat(lines).hasSize(2)
            assertThat(bd(lines[0]["unit_price"])).isEqualByComparingTo("40.00")
            assertThat(bd(lines[0]["unit_weight_kg"])).isEqualByComparingTo("0.500")
            assertThat(bd(lines[1]["unit_price"])).isEqualByComparingTo("25.00")
            assertThat(bd(lines[1]["unit_weight_kg"])).isEqualByComparingTo("0.300")
            id
        }
        assertThat(ids[0]).isNotEqualTo(ids[1])
        assertThat(data.stockOf(a)).isEqualTo(6)
        assertThat(data.stockOf(b)).isEqualTo(3)
    }

    @Test
    fun `CA3 reservationExpiresAt egal createdAt plus 900 secondes`() {
        clock.setTo(Instant.parse("2027-03-01T23:50:37Z"))
        val k = data.createCustomer("STANDARD")
        val a = data.createProduct("10.00", "0.100", 3)

        val r = postOrder(body(k, "FRANCE", line(a, 1)))

        assertThat(r.status).isEqualTo(201)
        val j = r.text()
        assertThat(j.str("$.createdAt")).isEqualTo("2027-03-01T23:50:37Z")
        assertThat(j.str("$.reservationExpiresAt")).isEqualTo("2027-03-02T00:05:37Z")
        assertThat(Instant.parse(j.str("$.reservationExpiresAt")).epochSecond - Instant.parse(j.str("$.createdAt")).epochSecond).isEqualTo(900)
        assertAmount(j, "10.00", "0.00", "0.00", "0.00", "10.00")
    }

    // ---------- 4.2 figé ----------

    @Test
    fun `CA4 statut client copie a la creation`() {
        val k = data.createCustomer("STANDARD")
        val a = data.createProduct("50.00", "0.500", 10)
        val json = body(k, "FRANCE", line(a, 1))

        val r1 = postOrder(json)
        data.updateCustomerStatus(k, "VIP")
        val r2 = postOrder(json)

        assertThat(r1.status).isEqualTo(201)
        assertThat(r1.text().str("$.customer.status")).isEqualTo("STANDARD")
        assertAmount(r1.text(), "50.00", "0.00", "0.00", "0.00", "50.00")
        assertThat(r2.status).isEqualTo(201)
        assertThat(r2.text().str("$.customer.status")).isEqualTo("VIP")
        assertAmount(r2.text(), "50.00", "5.00", "0.00", "0.00", "45.00")
        val row = data.orderRow(JsonPath.read<Number>(r1.text(), "$.id").toLong())
        assertThat(row["customer_status"]).isEqualTo("STANDARD")
        assertThat(bd(row["total"])).isEqualByComparingTo("50.00")
    }

    @Test
    fun `CA5 prix et poids du catalogue copies a la creation`() {
        val k = data.createCustomer("STANDARD")
        val a = data.createProduct("20.00", "0.500", 10)
        val json = body(k, "FRANCE", line(a, 1))

        val r1 = postOrder(json)
        data.updateProduct(a, "30.00", "1.500")
        val r2 = postOrder(json)

        assertThat(r1.status).isEqualTo(201)
        val l1 = lineJson(r1.text(), a)
        assertThat(BigDecimal(l1["unitPrice"].toString())).isEqualByComparingTo("20.00")
        assertThat(BigDecimal(l1["unitWeightKg"].toString())).isEqualByComparingTo("0.500")
        assertThat(BigDecimal(l1["lineAmount"].toString())).isEqualByComparingTo("20.00")
        assertThat(rawToken(r1.text(), "total")).isEqualTo("20.00")
        assertThat(r2.status).isEqualTo(201)
        val l2 = lineJson(r2.text(), a)
        assertThat(BigDecimal(l2["unitPrice"].toString())).isEqualByComparingTo("30.00")
        assertThat(BigDecimal(l2["unitWeightKg"].toString())).isEqualByComparingTo("1.500")
        assertThat(BigDecimal(l2["lineAmount"].toString())).isEqualByComparingTo("30.00")
        assertThat(rawToken(r2.text(), "shippingFee")).isEqualTo("2.00")
        assertThat(rawToken(r2.text(), "total")).isEqualTo("32.00")
        val id1 = JsonPath.read<Number>(r1.text(), "$.id").toLong()
        val line1 = data.orderLineRows(id1).single()
        assertThat(bd(line1["unit_price"])).isEqualByComparingTo("20.00")
        assertThat(bd(line1["unit_weight_kg"])).isEqualByComparingTo("0.500")
        assertThat(bd(data.orderRow(id1)["total"])).isEqualByComparingTo("20.00")
        assertThat(data.stockOf(a)).isEqualTo(8)
    }

    // ---------- 4.3 stock ----------

    @Test
    fun `CA6 stock decremente ligne par ligne`() {
        val k = data.createCustomer("STANDARD")
        val a = data.createProduct("10.00", "0.200", 10)
        val b = data.createProduct("5.00", "0.100", 4)
        val c = data.createProduct("7.00", "0.100", 6)

        val r = postOrder(body(k, "FRANCE", line(a, 3), line(b, 1)))

        assertThat(r.status).isEqualTo(201)
        assertAmount(r.text(), "35.00", "0.00", "0.00", "0.00", "35.00")
        assertThat(data.stockOf(a)).isEqualTo(7)
        assertThat(data.stockOf(b)).isEqualTo(3)
        assertThat(data.stockOf(c)).isEqualTo(6)
    }

    @Test
    fun `CA7 stock exactement suffisant puis refus`() {
        val k = data.createCustomer("STANDARD")
        val a = data.createProduct("10.00", "0.100", 5)

        val r1 = postOrder(body(k, "FRANCE", line(a, 5)))
        val r2 = postOrder(body(k, "FRANCE", line(a, 1)))

        assertThat(r1.status).isEqualTo(201)
        assertAmount(r1.text(), "50.00", "0.00", "0.00", "0.00", "50.00")
        assertThat(data.stockOf(a)).isEqualTo(0)
        assertProblem(r2, 409, "INSUFFICIENT_STOCK")
        assertThat(JsonPath.read<Number>(r2.text(), "$.productId").toLong()).isEqualTo(a)
        assertThat(JsonPath.read<Number>(r2.text(), "$.requestedQuantity").toInt()).isEqualTo(1)
        assertThat(JsonPath.read<Number>(r2.text(), "$.availableQuantity").toInt()).isEqualTo(0)
        assertThat(data.stockOf(a)).isEqualTo(0)
        assertThat(data.orderCountOf(k)).isEqualTo(1)
    }

    @Test
    fun `CA8 stock insuffisant d'une unite 409`() {
        val k = data.createCustomer("STANDARD")
        val a = data.createProduct("10.00", "0.100", 5)

        val r = postOrder(body(k, "FRANCE", line(a, 6)))

        assertProblem(r, 409, "INSUFFICIENT_STOCK")
        assertThat(JsonPath.read<Number>(r.text(), "$.productId").toLong()).isEqualTo(a)
        assertThat(JsonPath.read<Number>(r.text(), "$.requestedQuantity").toInt()).isEqualTo(6)
        assertThat(JsonPath.read<Number>(r.text(), "$.availableQuantity").toInt()).isEqualTo(5)
        assertThat(data.stockOf(a)).isEqualTo(5)
        assertThat(data.orderCountOf(k)).isEqualTo(0)
    }

    @Test
    fun `CA9 plusieurs lignes dont une insuffisante rien n'est reserve`() {
        val k = data.createCustomer("STANDARD")
        val a = data.createProduct("10.00", "0.100", 10)
        val b = data.createProduct("10.00", "0.100", 3)
        val c = data.createProduct("10.00", "0.100", 7)

        val r = postOrder(body(k, "FRANCE", line(c, 1), line(b, 4), line(a, 2)))

        assertProblem(r, 409, "INSUFFICIENT_STOCK")
        assertThat(JsonPath.read<Number>(r.text(), "$.productId").toLong()).isEqualTo(b)
        assertThat(JsonPath.read<Number>(r.text(), "$.requestedQuantity").toInt()).isEqualTo(4)
        assertThat(JsonPath.read<Number>(r.text(), "$.availableQuantity").toInt()).isEqualTo(3)
        assertThat(data.stockOf(a)).isEqualTo(10)
        assertThat(data.stockOf(b)).isEqualTo(3)
        assertThat(data.stockOf(c)).isEqualTo(7)
        assertThat(data.orderCountOf(k)).isEqualTo(0)
    }

    // ---------- 4.4 concurrence ----------

    private fun concurrently(bodies: List<String>): List<MockHttpServletResponse> {
        val pool = Executors.newFixedThreadPool(bodies.size)
        val ready = CountDownLatch(bodies.size)
        val start = CountDownLatch(1)
        try {
            val futures = bodies.map { b ->
                pool.submit<MockHttpServletResponse> {
                    ready.countDown()
                    start.await()
                    postOrder(b)
                }
            }
            ready.await()
            start.countDown()
            return futures.map { it.get() }
        } finally {
            pool.shutdownNow()
        }
    }

    private fun assertNo5xx(rs: List<MockHttpServletResponse>) =
        assertThat(rs.map { it.status }).describedAs("statuses").allMatch { it < 500 }

    @Test
    fun `CA10 derniere unite 5 requetes simultanees une seule reussit`() {
        repeat(5) {
            val k = data.createCustomer("STANDARD")
            val a = data.createProduct("10.00", "0.100", 1)
            val rs = concurrently(List(5) { body(k, "FRANCE", line(a, 1)) })

            assertNo5xx(rs)
            assertThat(rs.count { it.status == 201 }).isEqualTo(1)
            val conflicts = rs.filter { it.status == 409 }
            assertThat(conflicts).hasSize(4)
            conflicts.forEach {
                assertThat(it.text().str("$.code")).isEqualTo("INSUFFICIENT_STOCK")
                assertThat(JsonPath.read<Number>(it.text(), "$.requestedQuantity").toInt()).isEqualTo(1)
                assertThat(JsonPath.read<Number>(it.text(), "$.availableQuantity").toInt()).isEqualTo(0)
            }
            assertAmount(rs.single { it.status == 201 }.text(), "10.00", "0.00", "0.00", "0.00", "10.00")
            assertThat(data.stockOf(a)).isEqualTo(0)
            assertThat(data.orderCountOf(k)).isEqualTo(1)
        }
    }

    @Test
    fun `CA11 plusieurs unites par requete stock jamais negatif`() {
        repeat(3) {
            val k = data.createCustomer("STANDARD")
            val a = data.createProduct("10.00", "0.100", 5)
            val rs = concurrently(List(4) { body(k, "FRANCE", line(a, 2)) })

            assertNo5xx(rs)
            assertThat(rs.count { it.status == 201 }).isEqualTo(2)
            val conflicts = rs.filter { it.status == 409 }
            assertThat(conflicts).hasSize(2)
            conflicts.forEach {
                assertThat(it.text().str("$.code")).isEqualTo("INSUFFICIENT_STOCK")
                assertThat(JsonPath.read<Number>(it.text(), "$.requestedQuantity").toInt()).isEqualTo(2)
                assertThat(JsonPath.read<Number>(it.text(), "$.availableQuantity").toInt()).isEqualTo(1)
            }
            assertThat(data.stockOf(a)).isEqualTo(1)
            assertThat(data.orderCountOf(k)).isEqualTo(2)
        }
    }

    @Test
    fun `CA12 deux commandes a lignes en ordre inverse sans interblocage`() {
        repeat(10) {
            val k = data.createCustomer("STANDARD")
            val a = data.createProduct("10.00", "0.100", 1)
            val b = data.createProduct("10.00", "0.100", 1)
            val rs = concurrently(
                listOf(
                    body(k, "FRANCE", line(a, 1), line(b, 1)),
                    body(k, "FRANCE", line(b, 1), line(a, 1)),
                ),
            )

            assertNo5xx(rs)
            assertThat(rs.map { it.status }).containsExactlyInAnyOrder(201, 409)
            assertAmount(rs.single { it.status == 201 }.text(), "20.00", "0.00", "0.00", "0.00", "20.00")
            assertThat(rs.single { it.status == 409 }.text().str("$.code")).isEqualTo("INSUFFICIENT_STOCK")
            assertThat(data.stockOf(a)).isEqualTo(0)
            assertThat(data.stockOf(b)).isEqualTo(0)
            assertThat(data.orderCountOf(k)).isEqualTo(1)
        }
    }

    // ---------- 4.5 validation ----------

    private fun assertValidation(json: String, field: String, a: Long, k: Long) {
        val r = postOrder(json)
        assertProblem(r, 400, "VALIDATION_ERROR")
        assertThat(r.text().str("$.detail")).isNotBlank()
        assertThat(r.text()).describedAs("detail or errors must name '$field'").contains(field)
        assertThat(JsonPath.read<List<Map<String, Any>>>(r.text(), "$.errors")).isNotEmpty
        assertThat(data.stockOf(a)).isEqualTo(10)
        assertThat(data.orderCountOf(k)).isEqualTo(0)
    }

    private fun validationFixture(): Pair<Long, Long> =
        data.createCustomer("STANDARD") to data.createProduct("10.00", "0.100", 10)

    @Test
    fun `CA13 aucune ligne`() {
        val (k, a) = validationFixture()
        assertValidation("""{"customerId":$k,"shippingZone":"FRANCE","lines":[]}""", "lines", a, k)
        assertValidation("""{"customerId":$k,"shippingZone":"FRANCE"}""", "lines", a, k)
        assertValidation("""{"customerId":$k,"shippingZone":"FRANCE","lines":null}""", "lines", a, k)
    }

    @Test
    fun `CA14 quantite invalide`() {
        val (k, a) = validationFixture()
        fun withLine(l: String) = """{"customerId":$k,"shippingZone":"FRANCE","lines":[$l]}"""
        assertValidation(withLine("""{"productId":$a,"quantity":0}"""), "quantity", a, k)
        assertValidation(withLine("""{"productId":$a,"quantity":-1}"""), "quantity", a, k)
        assertValidation(withLine("""{"productId":$a}"""), "quantity", a, k)
        assertValidation(withLine("""{"quantity":1}"""), "productId", a, k)
    }

    @Test
    fun `CA15 produit en double`() {
        val (k, a) = validationFixture()
        val r = postOrder(body(k, "FRANCE", line(a, 1), line(a, 2)))
        assertProblem(r, 400, "VALIDATION_ERROR")
        assertThat(r.text()).contains(a.toString())
        assertThat(data.stockOf(a)).isEqualTo(10)
        assertThat(data.orderCountOf(k)).isEqualTo(0)
    }

    @Test
    fun `CA16 zone absente ou invalide`() {
        val (k, a) = validationFixture()
        val l = line(a, 1)
        assertValidation("""{"customerId":$k,"lines":[$l]}""", "shippingZone", a, k)
        for (zone in listOf("\"MARS\"", "\"\"", "null", "\"france\"")) {
            assertValidation("""{"customerId":$k,"shippingZone":$zone,"lines":[$l]}""", "shippingZone", a, k)
        }
    }

    @Test
    fun `CA17 customerId absent est une erreur 400 et non 422`() {
        val (k, a) = validationFixture()
        val l = line(a, 1)
        assertValidation("""{"shippingZone":"FRANCE","lines":[$l]}""", "customerId", a, k)
        assertValidation("""{"customerId":null,"shippingZone":"FRANCE","lines":[$l]}""", "customerId", a, k)
    }

    // ---------- 4.6 references inconnues ----------

    @Test
    fun `CA18 produit inconnu 422 rien reserve`() {
        val k = data.createCustomer("STANDARD")
        val a = data.createProduct("10.00", "0.100", 10)
        val x = a + 1_000_000

        val r = postOrder(body(k, "FRANCE", line(a, 2), line(x, 1)))

        assertProblem(r, 422, "UNKNOWN_PRODUCT")
        assertThat(r.text().str("$.detail")).contains(x.toString())
        assertThat(JsonPath.read<Number>(r.text(), "$.productId").toLong()).isEqualTo(x)
        assertThat(data.stockOf(a)).isEqualTo(10)
        assertThat(data.orderCountOf(k)).isEqualTo(0)
    }

    @Test
    fun `CA19 client inconnu 422`() {
        val a = data.createProduct("10.00", "0.100", 10)
        val y = 9_000_000L + a

        val r = postOrder(body(y, "FRANCE", line(a, 1)))

        assertProblem(r, 422, "UNKNOWN_CUSTOMER")
        assertThat(r.text().str("$.detail")).contains(y.toString())
        assertThat(JsonPath.read<Number>(r.text(), "$.customerId").toLong()).isEqualTo(y)
        assertThat(data.stockOf(a)).isEqualTo(10)
        assertThat(countOrders(y)).isEqualTo(0)
    }

    // ---------- 4.7 format des erreurs ----------

    @Test
    fun `CA20 ProblemDetail avec code et sans trace technique`() {
        val k = data.createCustomer("STANDARD")
        val a = data.createProduct("10.00", "0.100", 5)
        val cases = listOf(
            Triple("""{"customerId":$k,"shippingZone":"FRANCE","lines":[]}""", 400, "VALIDATION_ERROR"),
            Triple(body(k, "FRANCE", line(a, 6)), 409, "INSUFFICIENT_STOCK"),
            Triple(body(k, "FRANCE", line(a + 1_000_000, 1)), 422, "UNKNOWN_PRODUCT"),
        )
        for ((json, status, code) in cases) {
            val r = postOrder(json)
            assertProblem(r, status, code)
            val t = r.text()
            assertThat(JsonPath.read<Number>(t, "$.status").toInt()).isEqualTo(status)
            assertThat(t.str("$.title")).isNotBlank()
            assertThat(t.str("$.detail")).isNotBlank()
            assertThat(t).doesNotContain("Exception", "com.carbookr", "org.springframework", "stackTrace", "SELECT ", "UPDATE ")
        }
    }

    // ---------- 4.8 detail du montant ----------

    @Test
    fun `CA21 format 2 decimales et remises positives`() {
        val k = data.createCustomer("VIP")
        val a = data.createProduct("200.00", "3.000", 5)

        val r = postOrder(body(k, "FRANCE", line(a, 1)))

        assertThat(r.status).isEqualTo(201)
        val j = r.text()
        assertThat(j).contains(
            "\"subtotal\":200.00", "\"customerDiscount\":20.00", "\"volumeDiscount\":9.00",
            "\"shippingFee\":0.00", "\"total\":171.00", "\"unitWeightKg\":3.000", "\"unitPrice\":200.00",
        )
        assertThat(j).doesNotContain(":-")
    }

    @Test
    fun `CA22 seuils 100,00 et 100,01 poids 1,000 et 1,001`() {
        val k = data.createCustomer("STANDARD")
        val a1 = data.createProduct("100.00", "1.000", 5)
        val a2 = data.createProduct("100.01", "1.001", 5)

        val r1 = postOrder(body(k, "FRANCE", line(a1, 1)))
        val r2 = postOrder(body(k, "FRANCE", line(a2, 1)))

        assertThat(r1.status).isEqualTo(201)
        assertAmount(r1.text(), "100.00", "0.00", "0.00", "0.00", "100.00")
        assertThat(r2.status).isEqualTo(201)
        assertAmount(r2.text(), "100.01", "0.00", "5.00", "2.00", "97.01")
    }

    @Test
    fun `CA23 livraison offerte seuil 150,00 et 150,01`() {
        val k = data.createCustomer("STANDARD")
        val a1 = data.createProduct("150.00", "1.500", 5)
        val a2 = data.createProduct("150.01", "1.500", 5)

        val r1 = postOrder(body(k, "FRANCE", line(a1, 1)))
        val r2 = postOrder(body(k, "FRANCE", line(a2, 1)))

        assertThat(r1.status).isEqualTo(201)
        assertAmount(r1.text(), "150.00", "0.00", "7.50", "2.00", "144.50")
        assertThat(r2.status).isEqualTo(201)
        assertAmount(r2.text(), "150.01", "0.00", "7.50", "0.00", "142.51")
    }

    // ---------- complements derives des decisions (C11, C12) : hors CA numerotes ----------

    @Test
    fun `EXTRA priorite 400 avant 422 avant 409`() {
        val k = data.createCustomer("STANDARD")
        val a = data.createProduct("10.00", "0.100", 1)
        val unknown = a + 1_000_000
        // 400 (quantity 0) + 422 (unknown product) -> 400
        assertProblem(postOrder(body(k, "FRANCE", line(a, 0), line(unknown, 1))), 400, "VALIDATION_ERROR")
        // 422 (unknown product) + 409 (insufficient stock) -> 422
        assertProblem(postOrder(body(k, "FRANCE", line(a, 5), line(unknown, 1))), 422, "UNKNOWN_PRODUCT")
        // 400 (empty lines) + 422 (unknown customer) -> 400
        assertProblem(postOrder("""{"customerId":${a + 9_000_000},"shippingZone":"FRANCE","lines":[]}"""), 400, "VALIDATION_ERROR")
        assertThat(data.stockOf(a)).isEqualTo(1)
    }

    @ParameterizedTest
    @ValueSource(strings = [
        "{not json",
        """{"customerId":"abc","shippingZone":"FRANCE","lines":[{"productId":1,"quantity":1}]}""",
        """{"customerId":1.5,"shippingZone":"FRANCE","lines":[{"productId":1,"quantity":1}]}""",
        """{"customerId":0,"shippingZone":"FRANCE","lines":[{"productId":1,"quantity":1}]}""",
        """{"customerId":1,"shippingZone":"FRANCE","lines":[null]}""",
        """{"customerId":1,"shippingZone":"FRANCE","lines":[{"productId":1,"quantity":"2"}]}""",
        """{"customerId":1,"shippingZone":"FRANCE","lines":[{"productId":-3,"quantity":1}]}""",
    ])
    fun `EXTRA entrees mal formees 400 VALIDATION_ERROR`(json: String) {
        assertProblem(postOrder(json), 400, "VALIDATION_ERROR")
    }
}
