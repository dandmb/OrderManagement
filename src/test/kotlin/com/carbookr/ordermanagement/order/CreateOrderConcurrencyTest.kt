package com.carbookr.ordermanagement.order

import com.carbookr.ordermanagement.support.MutableClockConfiguration
import com.carbookr.ordermanagement.support.TestData
import com.carbookr.ordermanagement.support.TestcontainersConfiguration
import com.jayway.jsonpath.JsonPath
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.RepeatedTest
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.http.MediaType
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Simultaneous creations on the last units (C8): every request waits on a common start latch,
 * then all run at once on their own thread and their own transaction, against PostgreSQL.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration::class, MutableClockConfiguration::class)
class CreateOrderConcurrencyTest {

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Autowired
    private lateinit var jdbc: JdbcClient

    private lateinit var data: TestData

    @BeforeEach
    fun setUp() {
        data = TestData(jdbc)
    }

    @AfterEach
    fun tearDown() = data.deleteCreated()

    private data class Response(val status: Int, val body: String)

    private fun orderBody(customerId: Long, vararg lines: Pair<Long, Int>) =
        """{"customerId":$customerId,"shippingZone":"FRANCE","lines":[${
            lines.joinToString(",") { (productId, quantity) -> """{"productId":$productId,"quantity":$quantity}""" }
        }]}"""

    private fun postSimultaneously(bodies: List<String>): List<Response> {
        val executor = Executors.newFixedThreadPool(bodies.size)
        try {
            val start = CountDownLatch(1)
            val futures = bodies.map { body ->
                executor.submit<Response> {
                    start.await()
                    val response = mockMvc.perform(post("/orders").contentType(MediaType.APPLICATION_JSON).content(body))
                        .andReturn().response
                    Response(response.status, response.contentAsString)
                }
            }
            start.countDown()
            return futures.map { it.get(30, TimeUnit.SECONDS) }
        } finally {
            executor.shutdownNow()
        }
    }

    private fun List<Response>.withStatus(status: Int) = filter { it.status == status }

    private fun Response.json(path: String): Any = JsonPath.read(body, path)

    @RepeatedTest(5)
    fun `five simultaneous orders for the last unit, exactly one succeeds`() {
        val customer = data.createCustomer("STANDARD")
        val product = data.createProduct("10.00", "0.100", stock = 1)

        val responses = postSimultaneously(List(5) { orderBody(customer, product to 1) })

        assertThat(responses.map { it.status }).containsOnly(201, 409)
        assertThat(responses.withStatus(201)).singleElement().satisfies({ assertThat(it.body).contains("\"total\":10.00") })
        assertThat(responses.withStatus(409)).hasSize(4).allSatisfy {
            assertThat(it.json("$.code")).isEqualTo("INSUFFICIENT_STOCK")
            assertThat(it.json("$.requestedQuantity")).isEqualTo(1)
            assertThat(it.json("$.availableQuantity")).isEqualTo(0)
        }
        assertThat(data.stockOf(product)).isZero()
        assertThat(data.orderCountOf(customer)).isEqualTo(1)
    }

    @RepeatedTest(5)
    fun `four simultaneous orders of two units on a stock of five never make the stock negative`() {
        val customer = data.createCustomer("STANDARD")
        val product = data.createProduct("10.00", "0.100", stock = 5)

        val responses = postSimultaneously(List(4) { orderBody(customer, product to 2) })

        assertThat(responses.map { it.status }).containsOnly(201, 409)
        assertThat(responses.withStatus(201)).hasSize(2)
        assertThat(responses.withStatus(409)).hasSize(2).allSatisfy {
            assertThat(it.json("$.code")).isEqualTo("INSUFFICIENT_STOCK")
            assertThat(it.json("$.requestedQuantity")).isEqualTo(2)
            assertThat(it.json("$.availableQuantity")).isEqualTo(1)
        }
        assertThat(data.stockOf(product)).isEqualTo(1)
        assertThat(data.orderCountOf(customer)).isEqualTo(2)
    }

    /**
     * Probabilistic by nature: a deadlock needs both transactions to interleave between their two UPDATEs, which
     * no barrier can force. Proof by mutation (CTT-9): reserving in request order instead of ascending productId
     * made PostgreSQL report "deadlock detected" (500) in 4 repetitions out of 5; hence the 5 repetitions.
     */
    @RepeatedTest(5)
    fun `two simultaneous orders with the same products in reverse order do not deadlock`() {
        val customer = data.createCustomer("STANDARD")
        val productA = data.createProduct("10.00", "0.100", stock = 1)
        val productB = data.createProduct("10.00", "0.100", stock = 1)

        val responses = postSimultaneously(
            listOf(orderBody(customer, productA to 1, productB to 1), orderBody(customer, productB to 1, productA to 1)),
        )

        assertThat(responses.map { it.status }).containsExactlyInAnyOrder(201, 409)
        assertThat(responses.withStatus(201).single().body).contains("\"total\":20.00")
        assertThat(responses.withStatus(409).single().json("$.code")).isEqualTo("INSUFFICIENT_STOCK")
        assertThat(listOf(productA, productB).map(data::stockOf)).containsExactly(0, 0)
        assertThat(data.orderCountOf(customer)).isEqualTo(1)
    }
}
