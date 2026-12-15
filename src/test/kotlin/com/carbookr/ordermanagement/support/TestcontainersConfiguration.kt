package com.carbookr.ordermanagement.support

import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.context.annotation.Bean
import org.testcontainers.postgresql.PostgreSQLContainer
import org.testcontainers.utility.DockerImageName

/**
 * Test configuration exposing a PostgreSQL 17 container through `@ServiceConnection`.
 *
 * The container is a JVM-wide singleton: it is started once, on first use, and shared by every
 * Spring test context importing this configuration (`@Import(TestcontainersConfiguration::class)`).
 * Closing a context does not stop it; Testcontainers removes it when the JVM exits.
 */
@TestConfiguration(proxyBeanMethods = false)
class TestcontainersConfiguration {

    @Bean(destroyMethod = "")
    @ServiceConnection
    fun postgresContainer(): PostgreSQLContainer = postgres

    companion object {
        val postgres: PostgreSQLContainer by lazy {
            PostgreSQLContainer(DockerImageName.parse("postgres:17")).apply { start() }
        }
    }
}
