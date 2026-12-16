package com.carbookr.ordermanagement.order

import com.carbookr.ordermanagement.Application
import com.carbookr.ordermanagement.order.service.ReservationExpiryJob
import com.carbookr.ordermanagement.support.MutableClock
import com.carbookr.ordermanagement.support.MutableClockConfiguration
import com.carbookr.ordermanagement.support.TestData
import com.carbookr.ordermanagement.support.TestcontainersConfiguration
import com.jayway.jsonpath.JsonPath
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.ObjectProvider
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.WebApplicationType
import org.springframework.boot.builder.SpringApplicationBuilder
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.http.MediaType
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.scheduling.config.FixedDelayTask
import org.springframework.scheduling.config.ScheduledTaskHolder
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import java.time.Duration
import java.time.Instant

/** CA10: the job never runs in the standard test context (`orders.expiration.enabled=false`, C17-J7). */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration::class, MutableClockConfiguration::class)
class ReservationExpiryDisabledInTestsTest {

    @Autowired
    private lateinit var job: ObjectProvider<ReservationExpiryJob>

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Autowired
    private lateinit var clock: MutableClock

    @Autowired
    private lateinit var jdbc: JdbcClient

    private val data by lazy { TestData(jdbc) }

    @AfterEach
    fun tearDown() {
        data.deleteCreated()
        clock.setTo(MutableClockConfiguration.DEFAULT_INSTANT)
    }

    @Test
    fun `the job bean is absent when orders expiration is disabled`() {
        assertThat(job.ifAvailable).isNull()
    }

    @Test
    fun `CA10 an expired pending order stays pending for seconds when the job is not called`() {
        clock.setTo(MutableClockConfiguration.DEFAULT_INSTANT)
        val customer = data.createCustomer("STANDARD")
        val product = data.createProduct("10.00", "0.100", stock = 10)
        val body = """{"customerId":$customer,"shippingZone":"FRANCE","lines":[{"productId":$product,"quantity":2}]}"""
        val response = mockMvc.perform(post("/orders").contentType(MediaType.APPLICATION_JSON).content(body)).andReturn().response
        val orderId = JsonPath.read<Number>(response.contentAsString, "$.id").toLong()
        clock.setTo(Instant.parse("2026-12-15T10:30:00Z"))

        await().during(Duration.ofSeconds(3)).atMost(Duration.ofSeconds(5)).until {
            data.orderRow(orderId)["status"] == "PENDING" && data.stockOf(product) == 8
        }
    }
}

/**
 * CA10: enabled (default in the application), the job is scheduled with a fixed delay read from the configuration.
 * The context is started by the test and closed at its end, so that its scheduler never runs during other tests;
 * it reaches the shared container through its JDBC properties (a cached `@SpringBootTest` context would keep the
 * scheduler alive, and closing one owning the `@ServiceConnection` container would stop the container).
 */
class ReservationExpiryEnabledTest {

    @Test
    fun `the job is scheduled with the configured fixed delay when orders expiration is enabled`() {
        val postgres = TestcontainersConfiguration.postgres
        SpringApplicationBuilder(Application::class.java, MutableClockConfiguration::class.java)
            .web(WebApplicationType.NONE)
            .run(
                "--orders.expiration.enabled=true",
                "--orders.expiration.fixed-delay=PT5M",
                "--spring.datasource.url=${postgres.jdbcUrl}",
                "--spring.datasource.username=${postgres.username}",
                "--spring.datasource.password=${postgres.password}",
            ).use { context ->
                assertThat(context.getBeanProvider(ReservationExpiryJob::class.java).ifAvailable).isNotNull()
                val expiryTasks = context.getBean(ScheduledTaskHolder::class.java).scheduledTasks
                    .map { it.task }
                    .filter { it.toString().contains("expireReservations") }
                assertThat(expiryTasks).singleElement().isInstanceOfSatisfying(FixedDelayTask::class.java) {
                    assertThat(it.intervalDuration).isEqualTo(Duration.ofMinutes(5))
                }
            }
    }
}
