package com.carbookr.ordermanagement.support

import com.jayway.jsonpath.JsonPath
import org.assertj.core.api.Assertions.assertThat
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.assertj.MockMvcTester
import org.springframework.test.web.servlet.assertj.MvcTestResult
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import java.sql.Timestamp
import java.time.Instant
import java.time.OffsetDateTime

/** Body of `POST /orders` with one line per (productId, quantity). */
fun orderJson(customerId: Long, vararg lines: Pair<Long, Int>, zone: String = "FRANCE"): String =
    """{"customerId":$customerId,"shippingZone":"$zone","lines":[${
        lines.joinToString(",") { (productId, quantity) -> """{"productId":$productId,"quantity":$quantity}""" }
    }]}"""

/** `POST /orders` with [body], whatever the outcome. */
fun MockMvcTester.postOrder(body: String): MvcTestResult =
    post().uri("/orders").contentType(MediaType.APPLICATION_JSON).content(body).exchange()

/** `POST /orders` shipped to France, which must succeed (201). */
fun MockMvcTester.postOrderCreated(customerId: Long, vararg lines: Pair<Long, Int>): MvcTestResult =
    postOrder(orderJson(customerId, *lines)).also { assertThat(it).hasStatus(HttpStatus.CREATED) }

/** Id of an order created by `POST /orders` shipped to France. */
fun MockMvcTester.createOrder(customerId: Long, vararg lines: Pair<Long, Int>): Long = postOrderCreated(customerId, *lines).orderId()

/** Same as above with a plain [MockMvc], for the tests that send requests from several threads. */
fun MockMvc.createOrder(customerId: Long, vararg lines: Pair<Long, Int>): Long {
    val request = post("/orders").contentType(MediaType.APPLICATION_JSON).content(orderJson(customerId, *lines))
    val response = perform(request).andReturn().response
    assertThat(response.status).isEqualTo(HttpStatus.CREATED.value())
    return JsonPath.read<Number>(response.contentAsString, "$.id").toLong()
}

fun MvcTestResult.body(): String = response.contentAsString

fun MvcTestResult.orderId(): Long = JsonPath.read<Number>(body(), "$.id").toLong()

fun MvcTestResult.json(path: String): Any? = JsonPath.read(body(), path)

/** An error response: `ProblemDetail` with [status] and [code], no `Location`, and no technical detail (C11, C12). */
fun assertProblem(result: MvcTestResult, status: HttpStatus, code: String) {
    assertThat(result).hasStatus(status)
    assertThat(result).hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
    assertThat(result.response.getHeader("Location")).isNull()
    assertThat(result).bodyJson().extractingPath("$.status").isEqualTo(status.value())
    assertThat(result).bodyJson().extractingPath("$.code").isEqualTo(code)
    assertThat(result).bodyJson().extractingPath("$.title").asString().isNotBlank()
    assertThat(result).bodyJson().extractingPath("$.detail").asString().isNotBlank()
    assertThat(result.body())
        .doesNotContain("Exception", "com.carbookr", "org.springframework", "tools.jackson", "java.lang", "trace")
        .doesNotContain("SQL", "SELECT", "UPDATE")
}

/** A `TIMESTAMPTZ` column read by `JdbcClient`, whatever the type the driver returns. */
fun storedInstant(value: Any?): Instant? = when (value) {
    null -> null
    is OffsetDateTime -> value.toInstant()
    is Timestamp -> value.toInstant()
    else -> error("unexpected type ${value::class}")
}
