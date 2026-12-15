package com.carbookr.ordermanagement.support

import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Primary
import java.time.Instant

/** Replaces the system clock by a [MutableClock] (default instant of the CTT-9 criteria). */
@TestConfiguration(proxyBeanMethods = false)
class MutableClockConfiguration {

    @Bean
    @Primary
    fun mutableClock(): MutableClock = MutableClock(DEFAULT_INSTANT)

    companion object {
        val DEFAULT_INSTANT: Instant = Instant.parse("2026-12-15T10:00:00Z")
    }
}
