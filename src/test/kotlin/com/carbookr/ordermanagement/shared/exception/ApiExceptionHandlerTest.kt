package com.carbookr.ordermanagement.shared.exception

import com.carbookr.ordermanagement.support.TestcontainersConfiguration
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.system.CapturedOutput
import org.springframework.boot.test.system.OutputCaptureExtension
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.orm.ObjectOptimisticLockingFailureException
import org.springframework.test.web.servlet.assertj.MockMvcTester
import org.springframework.test.web.servlet.assertj.MvcTestResult
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RestController

@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension::class)
@Import(TestcontainersConfiguration::class, ApiExceptionHandlerTest.FailingController::class)
class ApiExceptionHandlerTest {

    /** Test-only endpoints, excluded from component scanning because nested in a test class. */
    @RestController
    class FailingController {

        @GetMapping("/test-errors/boom")
        fun boom(): String = throw IllegalStateException("secret technical detail")

        @GetMapping("/test-errors/conflict")
        fun conflict(): String = throw ObjectOptimisticLockingFailureException("Order", 7L)

        @GetMapping("/test-errors/items/{id}")
        fun item(@PathVariable id: Long): String = "item $id"
    }

    @Autowired
    private lateinit var mockMvc: MockMvcTester

    private fun assertProblem(result: MvcTestResult, status: HttpStatus, code: String) {
        assertThat(result).hasStatus(status)
        assertThat(result).hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
        assertThat(result).bodyJson().extractingPath("$.status").isEqualTo(status.value())
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo(code)
        assertThat(result).bodyJson().extractingPath("$.detail").asString().isNotBlank()
        assertThat(result.response.contentAsString).doesNotContain("Exception", "com.carbookr", "org.springframework", "trace")
    }

    @Test
    fun `an unsupported method is a 405 problem with a code`() {
        assertProblem(mockMvc.get().uri("/orders").exchange(), HttpStatus.METHOD_NOT_ALLOWED, "METHOD_NOT_ALLOWED")
    }

    @Test
    fun `an unsupported media type is a 415 problem with a code`() {
        val result = mockMvc.post().uri("/orders").contentType(MediaType.TEXT_PLAIN).content("hello").exchange()

        assertProblem(result, HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_MEDIA_TYPE")
    }

    @Test
    fun `an argument of the wrong type is a 400 VALIDATION_ERROR`() {
        assertProblem(mockMvc.get().uri("/test-errors/items/abc").exchange(), HttpStatus.BAD_REQUEST, "VALIDATION_ERROR")
    }

    @Test
    fun `an unexpected error is a 500 INTERNAL_ERROR without technical detail, logged as an error`(output: CapturedOutput) {
        val result = mockMvc.get().uri("/test-errors/boom").exchange()

        assertProblem(result, HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR")
        assertThat(result.response.contentAsString).doesNotContain("secret technical detail")
        assertThat(output.out).contains("ERROR").contains("secret technical detail")
    }

    @Test
    fun `a version conflict is a 409 CONCURRENT_MODIFICATION asking to reload, logged as a warning`(output: CapturedOutput) {
        val result = mockMvc.get().uri("/test-errors/conflict").exchange()

        assertProblem(result, HttpStatus.CONFLICT, "CONCURRENT_MODIFICATION")
        assertThat(result).bodyJson().extractingPath("$.detail")
            .isEqualTo("The order was modified by another request at the same time: reload it and try again.")
        assertThat(output.out).contains("WARN").contains("Concurrent modification")
    }
}
