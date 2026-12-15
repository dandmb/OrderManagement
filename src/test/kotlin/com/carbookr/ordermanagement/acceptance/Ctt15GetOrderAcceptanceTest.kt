package com.carbookr.ordermanagement.acceptance

import com.carbookr.ordermanagement.support.MutableClock
import com.carbookr.ordermanagement.support.MutableClockConfiguration
import com.carbookr.ordermanagement.support.TestData
import com.carbookr.ordermanagement.support.TestcontainersConfiguration
import com.jayway.jsonpath.JsonPath
import jakarta.persistence.EntityManagerFactory
import org.assertj.core.api.Assertions.assertThat
import org.hibernate.SessionFactory
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.http.MediaType
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import java.time.Instant

/**
 * Acceptance tests of CTT-15 (GET /orders/{id}), derived only from docs/stories/CTT-15-consultation-commande.md
 * and docs/decisions.md. Black box: HTTP only; orders are created through POST /orders.
 * Hibernate statistics are enabled in this class only, to count SQL statements (CA8).
 */
@SpringBootTest(properties = ["spring.jpa.properties.hibernate.generate_statistics=true"])
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration::class, MutableClockConfiguration::class)
class Ctt15GetOrderAcceptanceTest {

    @Autowired private lateinit var mockMvc: MockMvc
    @Autowired private lateinit var jdbc: JdbcClient
    @Autowired private lateinit var clock: MutableClock
    @Autowired private lateinit var emf: EntityManagerFactory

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

    private fun body(customerId: Long, vararg lines: String) =
        """{"customerId":$customerId,"shippingZone":"FRANCE","lines":[${lines.joinToString(",")}]}"""

    private fun postOrder(json: String): MockHttpServletResponse {
        val r = mockMvc.perform(post("/orders").contentType(MediaType.APPLICATION_JSON).content(json)).andReturn().response
        assertThat(r.status).describedAs("POST body=${r.contentAsString}").isEqualTo(201)
        return r
    }

    private fun getOrder(path: String): MockHttpServletResponse = mockMvc.perform(get(path)).andReturn().response

    private fun idOf(post: MockHttpServletResponse): Long = JsonPath.read<Number>(post.contentAsString, "$.id").toLong()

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
        assertThat(r.status).describedAs("HTTP status, body=${r.contentAsString}").isEqualTo(status)
        assertThat(r.contentType).startsWith("application/problem+json")
        val j = r.contentAsString
        assertThat(JsonPath.read<Int>(j, "$.status")).isEqualTo(status)
        assertThat(JsonPath.read<String>(j, "$.title")).isNotBlank()
        assertThat(JsonPath.read<String>(j, "$.code")).isEqualTo(code)
    }

    private fun assertNoTechnicalLeak(json: String) {
        assertThat(json).doesNotContain("Exception", "com.carbookr", "org.springframework", "\tat ", "SELECT ", "select ")
    }

    private fun sqlCount(): Long = emf.unwrap(SessionFactory::class.java).statistics.prepareStatementCount

    private fun orderCount(): Int = jdbc.sql("SELECT count(*) FROM orders").query(Int::class.java).single()

    // ---------- criteria ----------

    @Test
    fun `CA1 commande existante 200 corps identique au POST`() {
        clock.setTo(Instant.parse("2026-12-15T10:00:00.123456789Z"))
        val k = data.createCustomer("PREMIUM")
        val a = data.createProduct("40.00", "0.500", 10)
        val b = data.createProduct("25.00", "0.300", 5)
        assertThat(a).isLessThan(b)

        val created = postOrder(body(k, line(b, 1), line(a, 2)))
        val location = created.getHeader("Location")!!
        val r = getOrder(java.net.URI(location).path)

        assertThat(r.status).isEqualTo(200)
        assertThat(r.contentType).contains("json")
        val j = r.contentAsString
        assertThat(j).isEqualTo(created.contentAsString)
        assertThat(JsonPath.read<Number>(j, "$.id").toLong()).isEqualTo(idOf(created))
        assertThat(JsonPath.read<String>(j, "$.status")).isEqualTo("PENDING")
        assertThat(JsonPath.read<String>(j, "$.shippingZone")).isEqualTo("FRANCE")
        assertThat(JsonPath.read<Number>(j, "$.customer.id").toLong()).isEqualTo(k)
        assertThat(JsonPath.read<String>(j, "$.customer.status")).isEqualTo("PREMIUM")
        assertThat(JsonPath.read<List<Number>>(j, "$.lines[*].productId").map { it.toLong() }).containsExactly(a, b)
        assertThat(JsonPath.read<Int>(j, "$.lines[0].quantity")).isEqualTo(2)
        assertThat(JsonPath.read<Int>(j, "$.lines[1].quantity")).isEqualTo(1)
        assertThat(j).contains("\"unitPrice\":40.00", "\"unitWeightKg\":0.500", "\"lineAmount\":80.00")
        assertThat(j).contains("\"unitPrice\":25.00", "\"unitWeightKg\":0.300", "\"lineAmount\":25.00")
        assertAmount(j, "105.00", "5.25", "0.00", "2.00", "101.75")
        assertThat(JsonPath.read<String>(j, "$.createdAt")).isEqualTo("2026-12-15T10:00:00.123456Z")
        assertThat(JsonPath.read<String>(j, "$.reservationExpiresAt")).isEqualTo("2026-12-15T10:15:00.123456Z")
    }

    @Test
    fun `CA2 statut client lu tel qu'enregistre`() {
        val k = data.createCustomer("STANDARD")
        val a = data.createProduct("50.00", "0.500", 10)
        val created = postOrder(body(k, line(a, 1)))
        data.updateCustomerStatus(k, "VIP")

        val r = getOrder("/orders/${idOf(created)}")

        assertThat(r.status).isEqualTo(200)
        val j = r.contentAsString
        assertThat(JsonPath.read<String>(j, "$.customer.status")).isEqualTo("STANDARD")
        assertAmount(j, "50.00", "0.00", "0.00", "0.00", "50.00")
        assertThat(j).isEqualTo(created.contentAsString)
    }

    @Test
    fun `CA3 prix poids et montants lus tels qu'enregistres`() {
        val k = data.createCustomer("STANDARD")
        val a = data.createProduct("20.00", "0.500", 10)
        val created = postOrder(body(k, line(a, 1)))
        data.updateProduct(a, "30.00", "1.500")

        val r = getOrder("/orders/${idOf(created)}")

        assertThat(r.status).isEqualTo(200)
        val j = r.contentAsString
        assertThat(j).contains("\"unitPrice\":20.00", "\"unitWeightKg\":0.500", "\"lineAmount\":20.00")
        assertAmount(j, "20.00", "0.00", "0.00", "0.00", "20.00")
        assertThat(j).isEqualTo(created.contentAsString)
    }

    @Test
    fun `CA4 format a la lecture 2 decimales aux seuils 100,00 et 100,01`() {
        val k = data.createCustomer("STANDARD")
        val a1 = data.createProduct("100.00", "1.000", 5)
        val a2 = data.createProduct("100.01", "1.001", 5)
        val c1 = postOrder(body(k, line(a1, 1)))
        val c2 = postOrder(body(k, line(a2, 1)))

        val j1 = getOrder("/orders/${idOf(c1)}").also { assertThat(it.status).isEqualTo(200) }.contentAsString
        val j2 = getOrder("/orders/${idOf(c2)}").also { assertThat(it.status).isEqualTo(200) }.contentAsString

        assertThat(j1).contains("\"unitPrice\":100.00", "\"unitWeightKg\":1.000", "\"lineAmount\":100.00")
        assertAmount(j1, "100.00", "0.00", "0.00", "0.00", "100.00")
        assertThat(j2).contains("\"unitWeightKg\":1.001")
        assertAmount(j2, "100.01", "0.00", "5.00", "2.00", "97.01")
        assertThat(j1).isEqualTo(c1.contentAsString)
        assertThat(j2).isEqualTo(c2.contentAsString)
        for (j in listOf(j1, j2)) {
            assertThat(j).doesNotContain(":-")
            assertThat(j).doesNotContainPattern("\"(unitPrice|lineAmount|subtotal|customerDiscount|volumeDiscount|shippingFee|total)\":-?[0-9]+[,}]")
        }
    }

    @Test
    fun `CA5 commande inexistante 404 ORDER_NOT_FOUND`() {
        val k = data.createCustomer("STANDARD")
        val a = data.createProduct("10.00", "0.100", 5)
        val last = idOf(postOrder(body(k, line(a, 1))))
        val before = orderCount()

        for (id in listOf(9223372036854775807L, last + 1_000_000)) {
            val r = getOrder("/orders/$id")
            assertProblem(r, 404, "ORDER_NOT_FOUND")
            val j = r.contentAsString
            assertThat(JsonPath.read<Number>(j, "$.orderId").toLong()).isEqualTo(id)
            assertThat(JsonPath.read<String>(j, "$.detail")).contains(id.toString())
        }
        assertThat(orderCount()).isEqualTo(before)
    }

    @Test
    fun `CA6 identifiant non numerique 400 VALIDATION_ERROR`() {
        for (id in listOf("abc", "1.5", "1e3")) {
            val r = getOrder("/orders/$id")
            assertProblem(r, 400, "VALIDATION_ERROR")
            val j = r.contentAsString
            assertThat(JsonPath.read<List<Any>>(j, "$.errors")).describedAs("errors for $id").isNotEmpty()
            assertThat(JsonPath.read<String>(j, "$.errors[0].field")).describedAs("field for $id").isEqualTo("id")
            assertThat(JsonPath.read<String>(j, "$.errors[0].message")).isNotBlank()
        }
    }

    @Test
    fun `CA7 identifiant 0 negatif ou hors BIGINT 400 VALIDATION_ERROR`() {
        for (id in listOf("0", "-1", "9223372036854775808")) {
            val r = getOrder("/orders/$id")
            assertProblem(r, 400, "VALIDATION_ERROR")
            val j = r.contentAsString
            assertThat(JsonPath.read<List<Any>>(j, "$.errors")).describedAs("errors for $id").isNotEmpty()
            assertThat(JsonPath.read<String>(j, "$.errors[0].field")).describedAs("field for $id").isEqualTo("id")
            assertThat(JsonPath.read<String>(j, "$.errors[0].message")).isNotBlank()
        }
    }

    @Test
    fun `CA8 pas de N+1, requetes SQL identiques pour 1 et 20 lignes et au plus 2`() {
        val k = data.createCustomer("STANDARD")
        val products = (1..20).map { data.createProduct("10.00", "0.100", 5) }
        val x1 = idOf(postOrder(body(k, line(products[0], 1))))
        val x20 = idOf(postOrder(body(k, *products.map { line(it, 1) }.toTypedArray())))

        // warm-up so that one-off initialisation does not distort the counts
        getOrder("/orders/$x1")

        val stats = emf.unwrap(SessionFactory::class.java).statistics
        stats.clear()
        val r1 = getOrder("/orders/$x1")
        val count1 = sqlCount()
        stats.clear()
        val r20 = getOrder("/orders/$x20")
        val count20 = sqlCount()

        assertThat(r1.status).isEqualTo(200)
        assertThat(r20.status).isEqualTo(200)
        val j = r20.contentAsString
        assertThat(JsonPath.read<List<Any>>(j, "$.lines")).hasSize(20)
        assertAmount(j, "200.00", "0.00", "10.00", "0.00", "190.00")
        assertThat(count1).describedAs("statistics must be active (count > 0)").isGreaterThan(0)
        assertThat(count20).describedAs("SQL statements for 20 lines (1 line: $count1)").isEqualTo(count1)
        assertThat(count20).describedAs("SQL statements for 20 lines").isLessThanOrEqualTo(2)
    }

    @Test
    fun `CA9 erreurs ProblemDetail avec code sans trace technique`() {
        for ((path, status, code) in listOf(
            Triple("/orders/9223372036854775807", 404, "ORDER_NOT_FOUND"),
            Triple("/orders/abc", 400, "VALIDATION_ERROR"),
        )) {
            val r = getOrder(path)
            assertProblem(r, status, code)
            assertThat(JsonPath.read<String>(r.contentAsString, "$.detail")).isNotBlank()
            assertNoTechnicalLeak(r.contentAsString)
        }
    }

    @Test
    fun `CA10 route inconnue 404 NOT_FOUND et methode non supportee 405`() {
        val k = data.createCustomer("STANDARD")
        val a = data.createProduct("10.00", "0.100", 5)
        val created = postOrder(body(k, line(a, 1)))
        val id = idOf(created)

        val r404 = getOrder("/orders/1/inconnu")
        assertProblem(r404, 404, "NOT_FOUND")
        assertNoTechnicalLeak(r404.contentAsString)

        val r405 = mockMvc.perform(delete("/orders/$id")).andReturn().response
        assertProblem(r405, 405, "METHOD_NOT_ALLOWED")
        assertNoTechnicalLeak(r405.contentAsString)

        assertThat(getOrder("/orders/$id").contentAsString).isEqualTo(created.contentAsString)
    }
}
