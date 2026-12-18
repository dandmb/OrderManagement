package com.carbookr.ordermanagement.order.entity

import com.carbookr.ordermanagement.order.pricing.PricingLine
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import java.math.BigDecimal

/** One product of an order; price and weight are copied from the catalog at creation, immune to later catalog changes. */
@Entity
@Table(name = "order_line")
class OrderLine(
    @Column(name = "product_id", nullable = false, updatable = false)
    val productId: Long,

    @Column(nullable = false, updatable = false)
    val quantity: Int,

    @Column(name = "unit_price", nullable = false, updatable = false)
    val unitPrice: BigDecimal,

    @Column(name = "unit_weight_kg", nullable = false, updatable = false)
    val unitWeightKg: BigDecimal,
) {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false, updatable = false)
    var order: Order? = null
        protected set

    @Column(name = "line_amount", nullable = false, updatable = false)
    val lineAmount: BigDecimal = toPricingLine().amount

    internal fun toPricingLine() = PricingLine(quantity, unitPrice, unitWeightKg)

    internal fun attachTo(order: Order) {
        this.order = order
    }
}
