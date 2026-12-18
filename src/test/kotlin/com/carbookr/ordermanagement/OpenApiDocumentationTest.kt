package com.carbookr.ordermanagement

import com.carbookr.ordermanagement.support.TestcontainersConfiguration
import com.jayway.jsonpath.DocumentContext
import com.jayway.jsonpath.JsonPath
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.test.web.servlet.assertj.MockMvcTester

/** The OpenAPI contract served on `/v3/api-docs` matches the real behaviour of the API. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration::class)
class OpenApiDocumentationTest {

    @Autowired
    private lateinit var mockMvc: MockMvcTester

    private lateinit var apiDocs: DocumentContext

    @BeforeEach
    fun readApiDocs() {
        val result = mockMvc.get().uri("/v3/api-docs").exchange()
        assertThat(result).hasStatusOk()
        apiDocs = JsonPath.parse(result.response.contentAsString)
    }

    @Test
    fun `api documentation has a title, a version and a description`() {
        assertThat(apiDocs.read<String>("$.info.title")).isNotBlank()
        assertThat(apiDocs.read<String>("$.info.version")).isNotBlank()
        assertThat(apiDocs.read<String>("$.info.description")).isNotBlank()
    }

    @Test
    fun `order creation is documented as 201 with the Location header`() {
        val created = "$.paths['/orders'].post.responses['201']"

        assertThat(apiDocs.read<Map<String, Any>>("$.paths['/orders'].post.responses")).doesNotContainKey("200")
        assertThat(apiDocs.read<Map<String, Any>>("$created.headers")).containsKey("Location")
        assertThat(apiDocs.read<String>("$created.content['application/json'].schema['\$ref']"))
            .isEqualTo("#/components/schemas/OrderResponse")
    }

    @ParameterizedTest(name = "{0} {1} -> {2}")
    @CsvSource(
        "post, /orders, 201 400 409 422",
        "get, /orders/{id}, 200 400 404",
        "post, /orders/{id}/confirm, 200 400 404 409",
        "post, /orders/{id}/cancel, 200 400 404 409",
        "get, /customers/{id}/orders, 200 400 404",
    )
    fun `each operation documents its summary and exactly its possible responses`(method: String, path: String, codes: String) {
        val operation = "$.paths['$path'].$method"

        assertThat(apiDocs.read<String>("$operation.summary")).isNotBlank()
        assertThat(apiDocs.read<Map<String, Any>>("$operation.responses").keys)
            .containsExactlyInAnyOrderElementsOf(codes.split(" "))
    }

    @Test
    fun `every error response is a problem detail`() {
        val paths = apiDocs.read<Map<String, Map<String, Map<String, Any>>>>("$.paths")
        val errorResponses = paths.flatMap { (path, operations) ->
            operations.keys.flatMap { method ->
                apiDocs.read<Map<String, Any>>("$.paths['$path'].$method.responses").keys
                    .filter { it.startsWith("4") }
                    .map { "$.paths['$path'].$method.responses['$it']" }
            }
        }
        assertThat(errorResponses).hasSize(13)
        errorResponses.forEach { response ->
            assertThat(apiDocs.read<String>("$response.description")).describedAs(response).isNotBlank()
            assertThat(apiDocs.read<String>("$response.content['application/problem+json'].schema['\$ref']"))
                .describedAs(response)
                .isEqualTo("#/components/schemas/Problem")
        }
    }

    @Test
    fun `problem schema carries the code, the invalid fields and the business properties`() {
        val problem = "$.components.schemas.Problem"

        assertThat(apiDocs.read<Map<String, Any>>("$problem.properties").keys).contains(
            "type",
            "title",
            "status",
            "detail",
            "instance",
            "code",
            "errors",
            "orderId",
            "currentStatus",
        )
        assertThat(apiDocs.read<List<String>>("$problem.required")).contains("status", "code")
        assertThat(apiDocs.read<Map<String, Any>>("$problem.properties.errors.items.properties").keys)
            .containsExactlyInAnyOrder("field", "message")
    }
}
