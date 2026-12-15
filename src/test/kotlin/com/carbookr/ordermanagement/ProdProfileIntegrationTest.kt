package com.carbookr.ordermanagement

import com.carbookr.ordermanagement.support.TestcontainersConfiguration
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.web.servlet.assertj.MockMvcTester

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("prod")
@Import(TestcontainersConfiguration::class)
class ProdProfileIntegrationTest {

    @Autowired
    private lateinit var mockMvc: MockMvcTester

    @Test
    fun `openapi documentation is not served in prod`() {
        assertThat(mockMvc.get().uri("/v3/api-docs")).hasStatus(HttpStatus.NOT_FOUND)
    }

    @Test
    fun `swagger ui is not served in prod`() {
        assertThat(mockMvc.get().uri("/swagger-ui.html")).hasStatus(HttpStatus.NOT_FOUND)
    }

    companion object {
        @JvmStatic
        @DynamicPropertySource
        fun prodDatabase(registry: DynamicPropertyRegistry) {
            val postgres = TestcontainersConfiguration.postgres
            registry.add("DB_URL") { postgres.jdbcUrl }
            registry.add("DB_USER") { postgres.username }
            registry.add("DB_PASSWORD") { postgres.password }
        }
    }
}
