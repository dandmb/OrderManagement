package com.carbookr.ordermanagement.order.pricing

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatIllegalArgumentException
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.math.BigDecimal

class PricingLineTest {

    @Test
    fun `amount and weight multiply the unit values by the quantity`() {
        val line = PricingLine(3, BigDecimal("12.50"), BigDecimal("0.700"))

        assertThat(line.amount).isEqualTo(BigDecimal("37.50"))
        assertThat(line.weightKg).isEqualTo(BigDecimal("2.100"))
    }

    @ParameterizedTest(name = "quantity {0}")
    @CsvSource("0", "-1")
    fun `rejects a quantity below 1`(quantity: Int) {
        assertThatIllegalArgumentException()
            .isThrownBy { PricingLine(quantity, BigDecimal("10.00"), BigDecimal("0.500")) }
            .withMessage("quantity must be >= 1, was $quantity")
    }

    @ParameterizedTest(name = "unit price {0}")
    @CsvSource("0.00", "-0.01")
    fun `rejects a unit price that is not strictly positive`(unitPrice: String) {
        assertThatIllegalArgumentException()
            .isThrownBy { PricingLine(1, BigDecimal(unitPrice), BigDecimal("0.500")) }
            .withMessage("unitPrice must be > 0, was $unitPrice")
    }

    @ParameterizedTest(name = "unit weight {0} kg")
    @CsvSource("0.000", "-0.001")
    fun `rejects a unit weight that is not strictly positive`(unitWeightKg: String) {
        assertThatIllegalArgumentException()
            .isThrownBy { PricingLine(1, BigDecimal("10.00"), BigDecimal(unitWeightKg)) }
            .withMessage("unitWeightKg must be > 0, was $unitWeightKg")
    }
}
