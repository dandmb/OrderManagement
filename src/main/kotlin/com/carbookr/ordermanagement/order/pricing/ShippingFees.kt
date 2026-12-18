package com.carbookr.ordermanagement.order.pricing

import com.carbookr.ordermanagement.order.enums.ShippingZone
import java.math.BigDecimal
import java.math.RoundingMode

/** Shipping fees by zone and total weight . Never reduced by discounts. */
object ShippingFees {

    private val FRANCE_FREE_SHIPPING_THRESHOLD = BigDecimal("150.00")
    private val FRANCE_FREE_WEIGHT_KG = BigDecimal.ONE
    private val FRANCE_FEE_PER_KG = BigDecimal("2")
    private val EUROPE_BASE_FEE = BigDecimal("5")
    private val EUROPE_FEE_PER_KG = BigDecimal("3")
    private val WORLD_BASE_FEE = BigDecimal("15")
    private val WORLD_FEE_PER_KG = BigDecimal("5")

    /** Free shipping in France is based on the gross subtotal, before any discount. */
    fun shippingFee(zone: ShippingZone, grossSubtotal: BigDecimal, totalWeightKg: BigDecimal): BigDecimal {
        val fee = when (zone) {
            ShippingZone.FRANCE -> {
                if (grossSubtotal > FRANCE_FREE_SHIPPING_THRESHOLD) BigDecimal.ZERO else franceFee(totalWeightKg)
            }

            ShippingZone.EUROPE -> {
                EUROPE_BASE_FEE + EUROPE_FEE_PER_KG * startedKilos(totalWeightKg)
            }

            ShippingZone.WORLD -> {
                WORLD_BASE_FEE + WORLD_FEE_PER_KG * startedKilos(totalWeightKg)
            }
        }
        return fee.roundToCents()
    }

    private fun franceFee(totalWeightKg: BigDecimal): BigDecimal = if (totalWeightKg > FRANCE_FREE_WEIGHT_KG) {
        FRANCE_FEE_PER_KG * startedKilos(totalWeightKg - FRANCE_FREE_WEIGHT_KG)
    } else {
        BigDecimal.ZERO
    }

    /** Every started kilo is charged. */
    private fun startedKilos(weightKg: BigDecimal): BigDecimal = weightKg.setScale(0, RoundingMode.CEILING)
}
