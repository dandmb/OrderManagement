package com.carbookr.ordermanagement.support

import org.springframework.jdbc.core.simple.JdbcClient
import java.math.BigDecimal

/**
 * Fixtures written directly in the database: tests create their own customers and products, independent of the
 * demonstration data.
 * [deleteCreated] removes them, with their orders, so that the seed data stays untouched for other tests.
 */
class TestData(private val jdbc: JdbcClient) {

    private val customerIds = mutableListOf<Long>()
    private val productIds = mutableListOf<Long>()

    fun createCustomer(status: String): Long =
        jdbc.sql("INSERT INTO customer (name, status) VALUES ('Test customer', :status) RETURNING id")
            .param("status", status)
            .query(Long::class.java)
            .single()
            .also { customerIds += it }

    fun createProduct(unitPrice: String, unitWeightKg: String, stock: Int): Long =
        jdbc.sql(
            """
            INSERT INTO product (name, unit_price, unit_weight_kg, stock_quantity)
            VALUES ('Test product', :price, :weight, :stock) RETURNING id
            """,
        )
            .param("price", BigDecimal(unitPrice))
            .param("weight", BigDecimal(unitWeightKg))
            .param("stock", stock)
            .query(Long::class.java)
            .single()
            .also { productIds += it }

    fun stockOf(productId: Long): Int =
        jdbc.sql("SELECT stock_quantity FROM product WHERE id = :id").param("id", productId).query(Int::class.java).single()

    fun updateCustomerStatus(customerId: Long, status: String) {
        jdbc.sql("UPDATE customer SET status = :status WHERE id = :id").param("status", status).param("id", customerId).update()
    }

    fun updateProduct(productId: Long, unitPrice: String, unitWeightKg: String) {
        jdbc.sql("UPDATE product SET unit_price = :price, unit_weight_kg = :weight WHERE id = :id")
            .param("price", BigDecimal(unitPrice))
            .param("weight", BigDecimal(unitWeightKg))
            .param("id", productId)
            .update()
    }

    fun orderCountOf(customerId: Long): Int =
        jdbc.sql("SELECT count(*) FROM orders WHERE customer_id = :id").param("id", customerId).query(Int::class.java).single()

    fun orderRow(orderId: Long): Map<String, Any?> =
        jdbc.sql("SELECT * FROM orders WHERE id = :id").param("id", orderId).query().singleRow()

    fun orderLineRows(orderId: Long): List<Map<String, Any?>> =
        jdbc.sql("SELECT * FROM order_line WHERE order_id = :id ORDER BY product_id").param("id", orderId).query().listOfRows()

    /**
     * Cancels an order directly in the database with [reason], as the expiry job or the cancellation do: status
     * CANCELLED, deadline cleared, stock given back. Shortcut to reach a cancelled state without moving the clock nor
     * calling the API, e.g. inside a transaction that already holds the order's lock.
     */
    fun cancelOrderAndReleaseStock(orderId: Long, reason: String) {
        jdbc.sql(
            """
            UPDATE orders SET status = 'CANCELLED', cancellation_reason = :reason, reservation_expires_at = NULL,
            version = version + 1 WHERE id = :id
            """,
        )
            .param("reason", reason).param("id", orderId).update()
        jdbc.sql(
            """
            UPDATE product p SET stock_quantity = p.stock_quantity + l.quantity
            FROM order_line l WHERE l.order_id = :id AND l.product_id = p.id
            """,
        ).param("id", orderId).update()
    }

    fun deleteCreated() {
        if (customerIds.isNotEmpty()) {
            jdbc.sql("DELETE FROM order_line WHERE order_id IN (SELECT id FROM orders WHERE customer_id IN (:ids))")
                .param("ids", customerIds).update()
            jdbc.sql("DELETE FROM orders WHERE customer_id IN (:ids)").param("ids", customerIds).update()
            jdbc.sql("DELETE FROM customer WHERE id IN (:ids)").param("ids", customerIds).update()
        }
        if (productIds.isNotEmpty()) {
            jdbc.sql("DELETE FROM product WHERE id IN (:ids)").param("ids", productIds).update()
        }
        customerIds.clear()
        productIds.clear()
    }
}
