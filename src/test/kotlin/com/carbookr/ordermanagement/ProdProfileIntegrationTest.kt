package com.carbookr.ordermanagement

import com.carbookr.ordermanagement.support.TestcontainersConfiguration
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.web.servlet.assertj.MockMvcTester
import org.testcontainers.postgresql.PostgreSQLContainer

/**
 * The prod profile, on its own empty database of the shared container: no `@ServiceConnection` here, the connection
 * comes from `DB_URL` as in production, and the migrations of prod never meet those of dev in one schema history.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("prod")
class ProdProfileIntegrationTest {

    @Autowired
    private lateinit var mockMvc: MockMvcTester

    @Autowired
    private lateinit var jdbcClient: JdbcClient

    @Test
    fun `openapi documentation is not served in prod`() {
        assertThat(mockMvc.get().uri("/v3/api-docs")).hasStatus(HttpStatus.NOT_FOUND)
    }

    @Test
    fun `swagger ui is not served in prod`() {
        assertThat(mockMvc.get().uri("/swagger-ui.html")).hasStatus(HttpStatus.NOT_FOUND)
    }

    @Test
    fun `demonstration customers and products are not loaded in prod`() {
        val customers = jdbcClient.sql("SELECT count(*) FROM customer").query(Long::class.java).single()
        val products = jdbcClient.sql("SELECT count(*) FROM product").query(Long::class.java).single()

        assertThat(customers to products).isEqualTo(0L to 0L)
    }

    companion object {
        private const val PROD_DATABASE = "prod_profile"

        /** Created once per JVM, like the container. */
        private val prodDatabaseUrl: String by lazy {
            val postgres = TestcontainersConfiguration.postgres
            postgres.createConnection("").use { it.createStatement().execute("CREATE DATABASE $PROD_DATABASE") }
            "jdbc:postgresql://${postgres.host}:${postgres.getMappedPort(PostgreSQLContainer.POSTGRESQL_PORT)}/$PROD_DATABASE"
        }

        @JvmStatic
        @DynamicPropertySource
        fun prodDatabase(registry: DynamicPropertyRegistry) {
            val postgres = TestcontainersConfiguration.postgres
            registry.add("DB_URL") { prodDatabaseUrl }
            registry.add("DB_USER") { postgres.username }
            registry.add("DB_PASSWORD") { postgres.password }
        }
    }
}
