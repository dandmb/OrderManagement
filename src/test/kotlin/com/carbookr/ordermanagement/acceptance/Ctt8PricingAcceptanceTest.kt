package com.carbookr.ordermanagement.acceptance

import com.carbookr.ordermanagement.order.pricing.CustomerStatus
import com.carbookr.ordermanagement.order.pricing.CustomerStatus.PREMIUM
import com.carbookr.ordermanagement.order.pricing.CustomerStatus.STANDARD
import com.carbookr.ordermanagement.order.pricing.CustomerStatus.VIP
import com.carbookr.ordermanagement.order.pricing.OrderPricing
import com.carbookr.ordermanagement.order.pricing.PriceBreakdown
import com.carbookr.ordermanagement.order.pricing.PricingLine
import com.carbookr.ordermanagement.order.pricing.ShippingZone
import com.carbookr.ordermanagement.order.pricing.ShippingZone.EUROPE
import com.carbookr.ordermanagement.order.pricing.ShippingZone.FRANCE
import com.carbookr.ordermanagement.order.pricing.ShippingZone.WORLD
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.Arguments.arguments
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigDecimal
import java.util.stream.Stream

/**
 * Acceptance tests of CTT-8, derived only from docs/stories/CTT-8-remises-frais-port.md.
 * Black box on the public pricing entry point (no HTTP API yet, see CTT-9).
 * Expected values are written as strings so that the scale (2 decimals) is checked too.
 */
class Ctt8PricingAcceptanceTest {

    private fun line(qty: Int, price: String, weight: String) =
        PricingLine(qty, BigDecimal(price), BigDecimal(weight))

    private fun price(
        status: CustomerStatus,
        zone: ShippingZone,
        vararg lines: PricingLine,
    ): PriceBreakdown = OrderPricing.price(status, zone, lines.toList())

    /** Expected: subtotal, customer discount, volume discount, shipping, total (as 2-decimal strings). */
    private fun assertBreakdown(b: PriceBreakdown, st: String, rc: String, rv: String, port: String, total: String) {
        assertThat(b.subtotal.toPlainString()).describedAs("sous-total").isEqualTo(st)
        assertThat(b.customerDiscount.toPlainString()).describedAs("remise client").isEqualTo(rc)
        assertThat(b.volumeDiscount.toPlainString()).describedAs("remise volume").isEqualTo(rv)
        assertThat(b.shippingFee.toPlainString()).describedAs("port").isEqualTo(port)
        assertThat(b.total.toPlainString()).describedAs("total").isEqualTo(total)
    }

    private fun check(
        status: CustomerStatus, zone: ShippingZone, unitPrice: String, weight: String,
        st: String, rc: String, rv: String, port: String, total: String,
    ) = assertBreakdown(price(status, zone, line(1, unitPrice, weight)), st, rc, rv, port, total)

    // 3.1 Remises par statut

    @Test fun `CA1 STANDARD aucune remise`() =
        check(STANDARD, FRANCE, "50.00", "0.500", "50.00", "0.00", "0.00", "0.00", "50.00")

    @Test fun `CA2 PREMIUM 5 pourcent`() =
        check(PREMIUM, FRANCE, "80.00", "0.500", "80.00", "4.00", "0.00", "0.00", "76.00")

    @Test fun `CA3 VIP 10 pourcent`() =
        check(VIP, FRANCE, "80.00", "0.500", "80.00", "8.00", "0.00", "0.00", "72.00")

    // 3.2 Seuil remise volume

    @Test fun `CA4 seuil exact 100,00 pas de remise volume`() =
        check(STANDARD, FRANCE, "100.00", "1.000", "100.00", "0.00", "0.00", "0.00", "100.00")

    @Test fun `CA5 100,01 remise volume`() =
        check(STANDARD, FRANCE, "100.01", "1.000", "100.01", "0.00", "5.00", "0.00", "95.01")

    @Test fun `CA6 PREMIUM apres remise client 100,00 pile`() =
        check(PREMIUM, FRANCE, "105.26", "1.000", "105.26", "5.26", "0.00", "0.00", "100.00")

    @Test fun `CA7 PREMIUM apres remise client 100,01`() =
        check(PREMIUM, FRANCE, "105.27", "1.000", "105.27", "5.26", "5.00", "0.00", "95.01")

    @Test fun `CA8 VIP sous-total superieur a 100 mais apres remise client 99,00`() =
        check(VIP, FRANCE, "110.00", "1.000", "110.00", "11.00", "0.00", "0.00", "99.00")

    @Test fun `CA9a VIP seuil exact apres remise client`() =
        check(VIP, FRANCE, "111.11", "1.000", "111.11", "11.11", "0.00", "0.00", "100.00")

    @Test fun `CA9b VIP juste au dessus du seuil apres remise client`() =
        check(VIP, FRANCE, "111.12", "1.000", "111.12", "11.11", "5.00", "0.00", "95.01")

    @Test fun `CA10 cumul successif VIP 200 vers 171`() =
        check(VIP, FRANCE, "200.00", "3.000", "200.00", "20.00", "9.00", "0.00", "171.00")

    // 3.3 Port FRANCE

    @ParameterizedTest(name = "CA{0} FRANCE {1} kg -> port {2}")
    @CsvSource("11,1.000,0.00,50.00", "12,1.001,2.00,52.00", "13,2.000,2.00,52.00", "14,2.001,4.00,54.00")
    fun `CA11 a CA14 port FRANCE selon le poids`(ca: Int, weight: String, port: String, total: String) =
        check(STANDARD, FRANCE, "50.00", weight, "50.00", "0.00", "0.00", port, total)

    // 3.4 Livraison offerte

    @Test fun `CA15 brut 150,00 port du`() =
        check(STANDARD, FRANCE, "150.00", "1.500", "150.00", "0.00", "7.50", "2.00", "144.50")

    @Test fun `CA16 brut 150,01 port offert`() =
        check(STANDARD, FRANCE, "150.01", "1.500", "150.01", "0.00", "7.50", "0.00", "142.51")

    @Test fun `CA17 brut superieur a 150 mais net inferieur port offert`() =
        check(VIP, FRANCE, "160.00", "2.500", "160.00", "16.00", "7.20", "0.00", "136.80")

    @Test fun `CA18 brut 150,00 avec remises port du`() =
        check(VIP, FRANCE, "150.00", "2.500", "150.00", "15.00", "6.75", "4.00", "132.25")

    // 3.5 EUROPE et MONDE

    @Test fun `CA19 EUROPE 0,200 kg`() =
        check(STANDARD, EUROPE, "50.00", "0.200", "50.00", "0.00", "0.00", "8.00", "58.00")

    @Test fun `CA20 EUROPE 2,500 kg`() =
        check(STANDARD, EUROPE, "50.00", "2.500", "50.00", "0.00", "0.00", "14.00", "64.00")

    @ParameterizedTest(name = "CA21 EUROPE {0} kg -> port {1}")
    @CsvSource("1.000,8.00,58.00", "1.001,11.00,61.00")
    fun `CA21 EUROPE 1,000 kg puis 1,001 kg`(weight: String, port: String, total: String) =
        check(STANDARD, EUROPE, "50.00", weight, "50.00", "0.00", "0.00", port, total)

    @Test fun `CA22 MONDE 0,200 kg`() =
        check(STANDARD, WORLD, "50.00", "0.200", "50.00", "0.00", "0.00", "20.00", "70.00")

    @Test fun `CA23 MONDE 2,500 kg`() =
        check(STANDARD, WORLD, "50.00", "2.500", "50.00", "0.00", "0.00", "30.00", "80.00")

    @ParameterizedTest(name = "CA24 {0} {1} kg -> total {2}")
    @CsvSource("EUROPE,0.200,8.00,198.00", "WORLD,2.500,30.00,220.00")
    fun `CA24 pas de livraison offerte hors France`(zone: ShippingZone, weight: String, port: String, total: String) =
        check(STANDARD, zone, "200.00", weight, "200.00", "0.00", "10.00", port, total)

    // 3.6

    @Test fun `CA25 les remises ne portent pas sur le port`() =
        check(VIP, EUROPE, "200.00", "2.500", "200.00", "20.00", "9.00", "14.00", "185.00")

    // 3.7 Arrondis

    @Test fun `CA26 remise client demi-centime HALF_UP`() =
        check(PREMIUM, FRANCE, "10.10", "0.500", "10.10", "0.51", "0.00", "0.00", "9.59")

    @Test fun `CA27 remise volume demi-centime HALF_UP`() =
        check(STANDARD, FRANCE, "100.10", "1.000", "100.10", "0.00", "5.01", "0.00", "95.09")

    // 3.8 Plusieurs lignes

    @Test fun `CA28 poids total somme quantite fois poids unitaire sur deux lignes`() =
        assertBreakdown(
            price(PREMIUM, FRANCE, line(2, "30.00", "0.400"), line(3, "12.50", "0.700")),
            "97.50", "4.88", "0.00", "4.00", "96.62",
        )

    @Test fun `CA29 quantite superieure a 1 sur une ligne`() =
        assertBreakdown(
            price(STANDARD, FRANCE, line(3, "20.00", "0.400")),
            "60.00", "0.00", "0.00", "2.00", "62.00",
        )

    // 3.9 Invariants

    @ParameterizedTest(name = "CA30 {0} {1} prix {2} poids {3}")
    @MethodSource("validCombinations")
    fun `CA30 invariants du detail`(status: CustomerStatus, zone: ShippingZone, unitPrice: String, weight: String) {
        val lines = listOf(line(2, unitPrice, weight), line(1, "3.33", "0.001"))
        val b = OrderPricing.price(status, zone, lines)

        listOf(b.subtotal, b.customerDiscount, b.volumeDiscount, b.shippingFee, b.total).forEach {
            assertThat(it.scale()).describedAs("2 decimales pour $it").isEqualTo(2)
        }
        val afterCustomer = b.subtotal - b.customerDiscount
        assertThat(b.total).isEqualByComparingTo(afterCustomer - b.volumeDiscount + b.shippingFee)
        assertThat(b.total).isGreaterThanOrEqualTo(BigDecimal.ZERO)
        assertThat(b.shippingFee).isGreaterThanOrEqualTo(BigDecimal.ZERO)
        assertThat(b.customerDiscount).isGreaterThanOrEqualTo(BigDecimal.ZERO)
        assertThat(b.volumeDiscount).isGreaterThanOrEqualTo(BigDecimal.ZERO)
    }

    // Comportements implicites

    @Test fun `Implicite ligne de quantite 0 refusee`() {
        assertThatThrownBy { line(0, "10.00", "1.000") }.isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test fun `Implicite ligne de quantite negative refusee`() {
        assertThatThrownBy { line(-1, "10.00", "1.000") }.isInstanceOf(IllegalArgumentException::class.java)
    }

    @ParameterizedTest(name = "Implicite prix {0} refuse")
    @CsvSource("0.00", "-1.00")
    fun `Implicite prix nul ou negatif refuse`(price: String) {
        assertThatThrownBy { line(1, price, "1.000") }.isInstanceOf(IllegalArgumentException::class.java)
    }

    @ParameterizedTest(name = "Implicite poids {0} refuse")
    @CsvSource("0.000", "-0.500")
    fun `Implicite poids nul ou negatif refuse`(weight: String) {
        assertThatThrownBy { line(1, "10.00", weight) }.isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test fun `Implicite montants a 2 decimales meme avec entrees a 0 ou 1 decimale`() {
        val b = price(STANDARD, FRANCE, line(1, "50", "0.5"))
        assertBreakdown(b, "50.00", "0.00", "0.00", "0.00", "50.00")
    }

    companion object {
        @JvmStatic
        fun validCombinations(): Stream<Arguments> {
            // 11 (price, weight) pairs chosen around the thresholds (order = 2 x price + 3.33): 100, 150 and the kg steps.
            val pairs = listOf(
                "0.01" to "0.001", "10.10" to "0.200", "48.33" to "0.500", "48.34" to "1.000",
                "50.00" to "1.001", "73.33" to "2.000", "73.34" to "2.001", "105.26" to "0.400",
                "111.12" to "3.500", "500.00" to "7.777", "999.99" to "1.500",
            )
            return CustomerStatus.entries.flatMap { s ->
                ShippingZone.entries.flatMap { z ->
                    pairs.map { (p, w) -> arguments(s, z, p, w) }
                }
            }.stream()
        }
    }
}
