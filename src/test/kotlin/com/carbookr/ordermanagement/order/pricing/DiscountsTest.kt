package com.carbookr.ordermanagement.order.pricing

import com.carbookr.ordermanagement.customer.CustomerStatus
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.math.BigDecimal

// BigDecimal.equals compares value AND scale: isEqualTo(BigDecimal("4.00")) also enforces 2 decimals (A7c).
class DiscountsTest {

    @ParameterizedTest(name = "{1} on {0} -> {2}")
    @CsvSource(
        "50.00,  STANDARD, 0.00",
        "80.00,  PREMIUM,  4.00",
        "80.00,  VIP,      8.00",
        "200.00, VIP,      20.00",
    )
    fun `customer discount applies the rate of the customer status to the subtotal`(
        subtotal: String,
        status: CustomerStatus,
        expected: String,
    ) {
        assertThat(Discounts.customerDiscount(BigDecimal(subtotal), status)).isEqualTo(BigDecimal(expected))
    }

    @ParameterizedTest(name = "after customer discount {0} -> {1}")
    @CsvSource(
        "50.00,  0.00",
        "99.00,  0.00",
        "100.00, 0.00",
        "100.20, 5.01",
        "180.00, 9.00",
        "144.00, 7.20",
    )
    fun `volume discount is 5 percent only when the amount after customer discount is strictly above 100`(
        amountAfterCustomerDiscount: String,
        expected: String,
    ) {
        assertThat(Discounts.volumeDiscount(BigDecimal(amountAfterCustomerDiscount))).isEqualTo(BigDecimal(expected))
    }

    @ParameterizedTest(name = "{1} on {0} -> {2}")
    @CsvSource(
        "10.10,  PREMIUM, 0.51", // 0.505 -> 0.51 (CA26)
        "97.50,  PREMIUM, 4.88", // 4.875 -> 4.88 (CA28)
        "105.26, PREMIUM, 5.26", // 5.263 -> 5.26 (CA6)
        "111.12, VIP,     11.11", // 11.112 -> 11.11 (CA9b)
    )
    fun `customer discount is rounded to the cent half up`(subtotal: String, status: CustomerStatus, expected: String) {
        assertThat(Discounts.customerDiscount(BigDecimal(subtotal), status)).isEqualTo(BigDecimal(expected))
    }

    @ParameterizedTest(name = "after customer discount {0} -> {1}")
    @CsvSource(
        "100.10, 5.01", // 5.005 -> 5.01 (CA27)
        "100.01, 5.00", // 5.0005 -> 5.00 (CA5)
        "150.01, 7.50", // 7.5005 -> 7.50 (CA16)
    )
    fun `volume discount is rounded to the cent half up`(amountAfterCustomerDiscount: String, expected: String) {
        assertThat(Discounts.volumeDiscount(BigDecimal(amountAfterCustomerDiscount))).isEqualTo(BigDecimal(expected))
    }
}
