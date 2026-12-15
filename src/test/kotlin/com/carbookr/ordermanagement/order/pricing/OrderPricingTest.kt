package com.carbookr.ordermanagement.order.pricing

import com.carbookr.ordermanagement.customer.CustomerStatus
import com.carbookr.ordermanagement.customer.CustomerStatus.PREMIUM
import com.carbookr.ordermanagement.customer.CustomerStatus.STANDARD
import com.carbookr.ordermanagement.customer.CustomerStatus.VIP
import com.carbookr.ordermanagement.order.pricing.ShippingZone.EUROPE
import com.carbookr.ordermanagement.order.pricing.ShippingZone.FRANCE
import com.carbookr.ordermanagement.order.pricing.ShippingZone.WORLD
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.Arguments.arguments
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigDecimal

// BigDecimal.equals compares value AND scale, and so does PriceBreakdown.equals: 2 decimals are enforced (A7c).
class OrderPricingTest {

    @ParameterizedTest(name = "CA{0}: {1} {2} -> total {9}")
    @MethodSource("storySummaryTable")
    fun `prices an order as in the summary table of the story`(
        criterion: String,
        status: CustomerStatus,
        zone: ShippingZone,
        lines: List<PricingLine>,
        subtotal: String,
        customerDiscount: String,
        afterCustomerDiscount: String,
        volumeDiscount: String,
        shippingFee: String,
        total: String,
    ) {
        val breakdown = OrderPricing.price(status, zone, lines)

        assertThat(breakdown).isEqualTo(
            PriceBreakdown(
                subtotal = BigDecimal(subtotal),
                customerDiscount = BigDecimal(customerDiscount),
                volumeDiscount = BigDecimal(volumeDiscount),
                shippingFee = BigDecimal(shippingFee),
                total = BigDecimal(total),
            ),
        )
        assertThat(breakdown.subtotal - breakdown.customerDiscount).`as`("after customer discount")
            .isEqualTo(BigDecimal(afterCustomerDiscount))
    }

    @Test
    fun `total weight multiplies the unit weight by the quantity on every line (CA28)`() {
        // Summing unit weights only (1.100 kg) would give a 2.00 fee; 2.900 kg gives 4.00.
        val lines = listOf(line(2, "30.00", "0.400"), line(3, "12.50", "0.700"))

        val breakdown = OrderPricing.price(PREMIUM, FRANCE, lines)

        assertThat(breakdown.subtotal).isEqualTo(BigDecimal("97.50"))
        assertThat(breakdown.shippingFee).isEqualTo(BigDecimal("4.00"))
        assertThat(breakdown.total).isEqualTo(BigDecimal("96.62"))
    }

    @Test
    fun `quantity multiplies both price and weight on a single line (CA29)`() {
        // A single 0.400 kg unit would ship for free; 3 units weigh 1.200 kg.
        val breakdown = OrderPricing.price(STANDARD, FRANCE, listOf(line(3, "20.00", "0.400")))

        assertThat(breakdown.subtotal).isEqualTo(BigDecimal("60.00"))
        assertThat(breakdown.shippingFee).isEqualTo(BigDecimal("2.00"))
        assertThat(breakdown.total).isEqualTo(BigDecimal("62.00"))
    }

    companion object {

        private fun line(quantity: Int, unitPrice: String, unitWeightKg: String) =
            PricingLine(quantity, BigDecimal(unitPrice), BigDecimal(unitWeightKg))

        private fun single(unitPrice: String, weightKg: String) = listOf(line(1, unitPrice, weightKg))

        /** Section 4 of docs/stories/CTT-8-remises-frais-port.md, row by row (32 rows). */
        @JvmStatic
        fun storySummaryTable(): List<Arguments> = listOf(
            // CA, status, zone, lines, ST, RC, AC, RV, shipping, total
            arguments("1", STANDARD, FRANCE, single("50.00", "0.500"), "50.00", "0.00", "50.00", "0.00", "0.00", "50.00"),
            arguments("2", PREMIUM, FRANCE, single("80.00", "0.500"), "80.00", "4.00", "76.00", "0.00", "0.00", "76.00"),
            arguments("3", VIP, FRANCE, single("80.00", "0.500"), "80.00", "8.00", "72.00", "0.00", "0.00", "72.00"),
            arguments("4", STANDARD, FRANCE, single("100.00", "1.000"), "100.00", "0.00", "100.00", "0.00", "0.00", "100.00"),
            arguments("5", STANDARD, FRANCE, single("100.01", "1.000"), "100.01", "0.00", "100.01", "5.00", "0.00", "95.01"),
            arguments("6", PREMIUM, FRANCE, single("105.26", "1.000"), "105.26", "5.26", "100.00", "0.00", "0.00", "100.00"),
            arguments("7", PREMIUM, FRANCE, single("105.27", "1.000"), "105.27", "5.26", "100.01", "5.00", "0.00", "95.01"),
            arguments("8", VIP, FRANCE, single("110.00", "1.000"), "110.00", "11.00", "99.00", "0.00", "0.00", "99.00"),
            arguments("9a", VIP, FRANCE, single("111.11", "1.000"), "111.11", "11.11", "100.00", "0.00", "0.00", "100.00"),
            arguments("9b", VIP, FRANCE, single("111.12", "1.000"), "111.12", "11.11", "100.01", "5.00", "0.00", "95.01"),
            arguments("10", VIP, FRANCE, single("200.00", "3.000"), "200.00", "20.00", "180.00", "9.00", "0.00", "171.00"),
            arguments("11", STANDARD, FRANCE, single("50.00", "1.000"), "50.00", "0.00", "50.00", "0.00", "0.00", "50.00"),
            arguments("12", STANDARD, FRANCE, single("50.00", "1.001"), "50.00", "0.00", "50.00", "0.00", "2.00", "52.00"),
            arguments("13", STANDARD, FRANCE, single("50.00", "2.000"), "50.00", "0.00", "50.00", "0.00", "2.00", "52.00"),
            arguments("14", STANDARD, FRANCE, single("50.00", "2.001"), "50.00", "0.00", "50.00", "0.00", "4.00", "54.00"),
            arguments("15", STANDARD, FRANCE, single("150.00", "1.500"), "150.00", "0.00", "150.00", "7.50", "2.00", "144.50"),
            arguments("16", STANDARD, FRANCE, single("150.01", "1.500"), "150.01", "0.00", "150.01", "7.50", "0.00", "142.51"),
            arguments("17", VIP, FRANCE, single("160.00", "2.500"), "160.00", "16.00", "144.00", "7.20", "0.00", "136.80"),
            arguments("18", VIP, FRANCE, single("150.00", "2.500"), "150.00", "15.00", "135.00", "6.75", "4.00", "132.25"),
            arguments("19", STANDARD, EUROPE, single("50.00", "0.200"), "50.00", "0.00", "50.00", "0.00", "8.00", "58.00"),
            arguments("20", STANDARD, EUROPE, single("50.00", "2.500"), "50.00", "0.00", "50.00", "0.00", "14.00", "64.00"),
            arguments("21a", STANDARD, EUROPE, single("50.00", "1.000"), "50.00", "0.00", "50.00", "0.00", "8.00", "58.00"),
            arguments("21b", STANDARD, EUROPE, single("50.00", "1.001"), "50.00", "0.00", "50.00", "0.00", "11.00", "61.00"),
            arguments("22", STANDARD, WORLD, single("50.00", "0.200"), "50.00", "0.00", "50.00", "0.00", "20.00", "70.00"),
            arguments("23", STANDARD, WORLD, single("50.00", "2.500"), "50.00", "0.00", "50.00", "0.00", "30.00", "80.00"),
            arguments("24a", STANDARD, EUROPE, single("200.00", "0.200"), "200.00", "0.00", "200.00", "10.00", "8.00", "198.00"),
            arguments("24b", STANDARD, WORLD, single("200.00", "2.500"), "200.00", "0.00", "200.00", "10.00", "30.00", "220.00"),
            arguments("25", VIP, EUROPE, single("200.00", "2.500"), "200.00", "20.00", "180.00", "9.00", "14.00", "185.00"),
            arguments("26", PREMIUM, FRANCE, single("10.10", "0.500"), "10.10", "0.51", "9.59", "0.00", "0.00", "9.59"),
            arguments("27", STANDARD, FRANCE, single("100.10", "1.000"), "100.10", "0.00", "100.10", "5.01", "0.00", "95.09"),
            arguments(
                "28", PREMIUM, FRANCE, listOf(line(2, "30.00", "0.400"), line(3, "12.50", "0.700")),
                "97.50", "4.88", "92.62", "0.00", "4.00", "96.62",
            ),
            arguments("29", STANDARD, FRANCE, listOf(line(3, "20.00", "0.400")), "60.00", "0.00", "60.00", "0.00", "2.00", "62.00"),
        )
    }
}
