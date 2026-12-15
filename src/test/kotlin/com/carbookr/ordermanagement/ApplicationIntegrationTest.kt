package com.carbookr.ordermanagement

import com.carbookr.ordermanagement.support.TestcontainersConfiguration
import org.assertj.core.api.Assertions.assertThat
import org.flywaydb.core.Flyway
import org.flywaydb.core.api.MigrationState
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.test.web.servlet.assertj.MockMvcTester
import java.time.Clock
import java.time.ZoneOffset

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration::class)
class ApplicationIntegrationTest {

    @Autowired
    private lateinit var flyway: Flyway

    @Autowired
    private lateinit var jdbcClient: JdbcClient

    @Autowired
    private lateinit var clock: Clock

    @Autowired
    private lateinit var mockMvc: MockMvcTester

    @Test
    fun `flyway has applied every known migration successfully`() {
        val migrations = flyway.info().all()

        assertThat(migrations).isNotEmpty
        assertThat(migrations).allSatisfy { assertThat(it.state).isEqualTo(MigrationState.SUCCESS) }
    }

    @Test
    fun `seed data contains three customers, one per status`() {
        val customers = jdbcClient.sql("SELECT id, status FROM customer ORDER BY id")
            .query { rs, _ -> rs.getLong("id") to rs.getString("status") }
            .list()

        assertThat(customers).containsExactly(1L to "STANDARD", 2L to "PREMIUM", 3L to "VIP")
    }

    @Test
    fun `seed data contains five products with ids 1 to 5`() {
        val productIds = jdbcClient.sql("SELECT id FROM product ORDER BY id").query(Long::class.java).list()

        assertThat(productIds).containsExactly(1L, 2L, 3L, 4L, 5L)
    }

    @Test
    fun `seed product 5 has a low stock of 2`() {
        val stock = jdbcClient.sql("SELECT stock_quantity FROM product WHERE id = 5").query(Int::class.java).single()

        assertThat(stock).isEqualTo(2)
    }

    @Test
    fun `clock bean uses UTC`() {
        assertThat(clock.zone).isEqualTo(ZoneOffset.UTC)
    }

    @Test
    fun `actuator health reports UP`() {
        assertThat(mockMvc.get().uri("/actuator/health"))
            .hasStatusOk()
            .bodyJson()
            .extractingPath("$.status")
            .isEqualTo("UP")
    }

    @Test
    fun `actuator does not expose endpoints other than health and info`() {
        assertThat(mockMvc.get().uri("/actuator/env")).hasStatus(HttpStatus.NOT_FOUND)
    }

    @Test
    fun `openapi documentation is served`() {
        assertThat(mockMvc.get().uri("/v3/api-docs")).hasStatusOk()
    }
}
