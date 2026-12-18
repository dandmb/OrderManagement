package com.carbookr.ordermanagement.order.pricing

import com.carbookr.ordermanagement.order.enums.ShippingZone
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.math.BigDecimal

// BigDecimal.equals compares value AND scale: isEqualTo(BigDecimal("2.00")) also enforces 2 decimals.
class ShippingFeesTest {

    @ParameterizedTest(name = "FRANCE {0} kg -> {1}")
    @CsvSource(
        "0.500, 0.00",
        "1.000, 0.00", // CA11: not strictly above 1 kg
        "1.001, 2.00", // CA12: ceil(0.001) = 1
        "1.200, 2.00", // CA29
        "2.000, 2.00", // CA13: ceil(1.000) = 1
        "2.001, 4.00", // CA14: ceil(1.001) = 2
        "2.500, 4.00", // CA18
        "2.900, 4.00", // CA28
    )
    fun `france charges 2 euros per started kilo above the first one`(totalWeightKg: String, expected: String) {
        val fee = ShippingFees.shippingFee(ShippingZone.FRANCE, BigDecimal("50.00"), BigDecimal(totalWeightKg))

        assertThat(fee).isEqualTo(BigDecimal(expected))
    }

    @ParameterizedTest(name = "FRANCE subtotal {0}, {1} kg -> {2}")
    @CsvSource(
        "150.00, 1.500, 2.00", // CA15: not strictly above 150
        "150.00, 2.500, 4.00", // CA18
        "150.01, 1.500, 0.00", // CA16
        "160.00, 2.500, 0.00", // CA17: gross subtotal above 150, even if net is not
        "200.00, 3.000, 0.00", // CA10
    )
    fun `france shipping is free when the gross subtotal is strictly above 150`(
        subtotal: String,
        totalWeightKg: String,
        expected: String,
    ) {
        val fee = ShippingFees.shippingFee(ShippingZone.FRANCE, BigDecimal(subtotal), BigDecimal(totalWeightKg))

        assertThat(fee).isEqualTo(BigDecimal(expected))
    }

    @ParameterizedTest(name = "{0} subtotal {1}, {2} kg -> {3}")
    @CsvSource(
        "EUROPE, 50.00,  0.200, 8.00", // CA19: 5 + 3 x 1
        "EUROPE, 50.00,  1.000, 8.00", // CA21a: 5 + 3 x 1
        "EUROPE, 50.00,  1.001, 11.00", // CA21b: 5 + 3 x 2
        "EUROPE, 50.00,  2.500, 14.00", // CA20: 5 + 3 x 3
        "WORLD,  50.00,  0.200, 20.00", // CA22: 15 + 5 x 1
        "WORLD,  50.00,  2.500, 30.00", // CA23: 15 + 5 x 3
        "EUROPE, 200.00, 0.200, 8.00", // CA24a: never free outside France
        "WORLD,  200.00, 2.500, 30.00", // CA24b: never free outside France
    )
    fun `europe and world charge a base fee plus a price per started kilo, never free`(
        zone: ShippingZone,
        subtotal: String,
        totalWeightKg: String,
        expected: String,
    ) {
        val fee = ShippingFees.shippingFee(zone, BigDecimal(subtotal), BigDecimal(totalWeightKg))

        assertThat(fee).isEqualTo(BigDecimal(expected))
    }
}
