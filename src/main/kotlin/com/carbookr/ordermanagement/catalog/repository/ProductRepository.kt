package com.carbookr.ordermanagement.catalog.repository

import com.carbookr.ordermanagement.catalog.entity.Product
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface ProductRepository : JpaRepository<Product, Long> {

    /**
     * Atomic conditional decrement (A13, C6): the row lock taken by the UPDATE serializes concurrent
     * reservations and the condition is re-evaluated on the committed value, so the stock never goes negative.
     * Returns the number of updated rows: 0 when the stock is insufficient.
     */
    @Modifying(flushAutomatically = true)
    @Query(
        """
        update Product p set p.stockQuantity = p.stockQuantity - :quantity
        where p.id = :productId and p.stockQuantity >= :quantity
        """,
    )
    fun decrementStock(@Param("productId") productId: Long, @Param("quantity") quantity: Int): Int

    /**
     * Atomic increment (A5, C16-L5): computed by the database on the committed value, never lost to a concurrent write.
     * No automatic flush: the caller flushes its own changes first (e.g. the cancelled order), so that the order is
     * always locked before the products (C16-L7).
     */
    @Modifying
    @Query("update Product p set p.stockQuantity = p.stockQuantity + :quantity where p.id = :productId")
    fun incrementStock(@Param("productId") productId: Long, @Param("quantity") quantity: Int)

    /** Current stock read from the database (bypasses entities possibly cached in the persistence context). */
    @Query("select p.stockQuantity from Product p where p.id = :productId")
    fun findStockQuantity(@Param("productId") productId: Long): Int?
}
