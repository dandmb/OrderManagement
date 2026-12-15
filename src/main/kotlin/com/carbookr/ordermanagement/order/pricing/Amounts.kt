package com.carbookr.ordermanagement.order.pricing

import java.math.BigDecimal
import java.math.RoundingMode

private const val CENT_SCALE = 2

internal val ZERO_AMOUNT: BigDecimal = BigDecimal.ZERO.setScale(CENT_SCALE)

/** Every amount of the price breakdown is rounded to the cent, HALF_UP (A7). */
internal fun BigDecimal.roundToCents(): BigDecimal = setScale(CENT_SCALE, RoundingMode.HALF_UP)
