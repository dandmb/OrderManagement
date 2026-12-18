package com.carbookr.ordermanagement.catalog.repository

import com.carbookr.ordermanagement.catalog.entity.Product
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface ProductRepository : JpaRepository<Product, Long> {

    /**
     * Atomic conditional decrement: the row lock taken by the UPDATE serializes concurrent
     * reservations and the condition is re-evaluated on the committed value, so the stock never goes negative.
     * Returns the number of updated rows: 0 when the stock is insufficient.
     */
    @Modifying
    @Query(
        """
        update Product p set p.stockQuantity = p.stockQuantity - :quantity
        where p.id = :productId and p.stockQuantity >= :quantity
        """,
    )
    fun decrementStock(
        @Param("productId") productId: Long,
        @Param("quantity") quantity: Int,
    ): Int

    /**
     * Atomic increment: computed by the database on the committed value, never lost to a concurrent write.
     */
    @Modifying
    @Query("update Product p set p.stockQuantity = p.stockQuantity + :quantity where p.id = :productId")
    fun incrementStock(
        @Param("productId") productId: Long,
        @Param("quantity") quantity: Int,
    )

    /** Current stock read from the database (bypasses entities possibly cached in the persistence context). */
    @Query("select p.stockQuantity from Product p where p.id = :productId")
    fun findStockQuantity(
        @Param("productId") productId: Long,
    ): Int?
}
