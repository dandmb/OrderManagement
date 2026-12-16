package com.carbookr.ordermanagement.support

import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.context.annotation.Bean
import org.testcontainers.postgresql.PostgreSQLContainer
import org.testcontainers.utility.DockerImageName

/** PostgreSQL 17 container shared by every test context of the JVM, started on first use and never stopped by a context. */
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
