package com.carbookr.ordermanagement.order.dto

import com.carbookr.ordermanagement.customer.CustomerStatus
import com.carbookr.ordermanagement.order.entity.CancellationReason
import com.carbookr.ordermanagement.order.entity.Order
import com.carbookr.ordermanagement.order.entity.OrderLine
import com.carbookr.ordermanagement.order.entity.OrderStatus
import com.carbookr.ordermanagement.order.pricing.PriceBreakdown
import com.carbookr.ordermanagement.order.pricing.ShippingZone
import java.math.BigDecimal
import java.time.Instant

/**
 * Order as returned by the API. Amounts keep their scale: 2 decimals, weights 3 decimals.
 * [reservationExpiresAt] is null once confirmed or cancelled, [cancellationReason] null unless cancelled: both are
 * always serialized, with a null value, so that clients see a stable set of fields.
 */
data class OrderResponse(
    val id: Long,
    val customer: CustomerResponse,
    val status: OrderStatus,
    val shippingZone: ShippingZone,
    val lines: List<OrderLineResponse>,
    val amount: AmountResponse,
    val createdAt: Instant,
    val reservationExpiresAt: Instant?,
    val cancellationReason: CancellationReason?,
) {
    companion object {
        fun from(order: Order) = OrderResponse(
            id = checkNotNull(order.id) { "order must be persisted" },
            customer = CustomerResponse(order.customerId, order.customerStatus),
            status = order.status,
            shippingZone = order.shippingZone,
            lines = order.lines.map(OrderLineResponse::from),
            amount = AmountResponse.from(order.amount),
            createdAt = order.createdAt,
            reservationExpiresAt = order.reservationExpiresAt,
            cancellationReason = order.cancellationReason,
        )
    }
}

data class CustomerResponse(
    val id: Long,
    val status: CustomerStatus,
)

data class OrderLineResponse(
    val productId: Long,
    val quantity: Int,
    val unitPrice: BigDecimal,
    val unitWeightKg: BigDecimal,
    val lineAmount: BigDecimal,
) {
    companion object {
        fun from(line: OrderLine) =
            OrderLineResponse(line.productId, line.quantity, line.unitPrice, line.unitWeightKg, line.lineAmount)
    }
}

data class AmountResponse(
    val subtotal: BigDecimal,
    val customerDiscount: BigDecimal,
    val volumeDiscount: BigDecimal,
    val shippingFee: BigDecimal,
    val total: BigDecimal,
) {
    companion object {
        fun from(amount: PriceBreakdown) = AmountResponse(
            amount.subtotal,
            amount.customerDiscount,
            amount.volumeDiscount,
            amount.shippingFee,
            amount.total,
        )
    }
}
