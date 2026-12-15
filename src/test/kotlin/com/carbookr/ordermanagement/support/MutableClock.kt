package com.carbookr.ordermanagement.support

import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Test clock fixed on an instant (UTC) that only moves when [advance] or [setTo] is called.
 */
class MutableClock(initial: Instant) : Clock() {

    @Volatile
    private var current: Instant = initial

    fun advance(duration: Duration) {
        current = current.plus(duration)
    }

    fun setTo(instant: Instant) {
        current = instant
    }

    override fun instant(): Instant = current

    override fun getZone(): ZoneId = ZoneOffset.UTC

    override fun withZone(zone: ZoneId): Clock =
        if (zone == ZoneOffset.UTC) this else throw UnsupportedOperationException("MutableClock is UTC only")
}
