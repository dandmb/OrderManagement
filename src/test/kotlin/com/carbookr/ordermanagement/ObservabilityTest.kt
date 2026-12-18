package com.carbookr.ordermanagement

import com.carbookr.ordermanagement.catalog.StockService
import com.carbookr.ordermanagement.order.repository.OrderRepository
import com.carbookr.ordermanagement.order.service.ReservationExpiryJob
import com.carbookr.ordermanagement.support.TestcontainersConfiguration
import io.micrometer.core.instrument.MeterRegistry
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.test.web.servlet.assertj.MockMvcTester
import org.springframework.transaction.support.TransactionTemplate
import java.time.Clock

/** Operational endpoints: Prometheus metrics, business metrics included, and build information. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration::class)
class ObservabilityTest {

    @Autowired
    private lateinit var mockMvc: MockMvcTester

    @Autowired
    private lateinit var meterRegistry: MeterRegistry

    @Autowired
    private lateinit var orderRepository: OrderRepository

    @Autowired
    private lateinit var stockService: StockService

    @Autowired
    private lateinit var transactionTemplate: TransactionTemplate

    @Autowired
    private lateinit var clock: Clock

    @Test
    fun `the prometheus endpoint exposes the business metrics`() {
        // The scheduled job is disabled in tests (C17-J7): it is created here on the application registry.
        ReservationExpiryJob(orderRepository, stockService, transactionTemplate, clock, meterRegistry)

        val result = mockMvc.get().uri("/actuator/prometheus").exchange()

        assertThat(result).hasStatusOk()
        assertThat(result.response.contentAsString)
            .contains("orders_reservations_expired_total")
            .contains("orders_reservation_expiry_pass_seconds_count")
            .contains("orders_concurrent_modifications_total")
            .contains("jvm_memory_used_bytes")
    }

    @Test
    fun `the info endpoint gives the name, version and time of the build`() {
        val result = mockMvc.get().uri("/actuator/info").exchange()

        assertThat(result).hasStatusOk()
        assertThat(result).bodyJson().extractingPath("$.build.name").isEqualTo("order-management")
        assertThat(result).bodyJson().extractingPath("$.build.version").asString().isNotBlank()
        assertThat(result).bodyJson().extractingPath("$.build.time").asString().isNotBlank()
    }
}
