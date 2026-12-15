package com.carbookr.ordermanagement.support

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset

class MutableClockTest {

    private val start = Instant.parse("2026-01-15T10:00:00Z")

    @Test
    fun `returns the initial instant until advanced`() {
        val clock = MutableClock(start)

        assertThat(clock.instant()).isEqualTo(start)
        assertThat(clock.instant()).isEqualTo(start)
    }

    @Test
    fun `advance moves the current instant forward by the given duration`() {
        val clock = MutableClock(start)

        clock.advance(Duration.ofMinutes(15))
        clock.advance(Duration.ofSeconds(1))

        assertThat(clock.instant()).isEqualTo(Instant.parse("2026-01-15T10:15:01Z"))
    }

    @Test
    fun `setTo moves the current instant to the given instant`() {
        val clock = MutableClock(start)

        clock.setTo(Instant.parse("2027-03-01T23:50:37Z"))

        assertThat(clock.instant()).isEqualTo(Instant.parse("2027-03-01T23:50:37Z"))
    }

    @Test
    fun `uses UTC as its zone`() {
        assertThat(MutableClock(start).zone).isEqualTo(ZoneOffset.UTC)
    }
}
