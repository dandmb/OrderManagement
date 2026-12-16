package com.carbookr.ordermanagement.catalog

import com.carbookr.ordermanagement.catalog.repository.ProductRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional

/** Public API of the catalog module: product lookup, stock reservation and release. */
@Service
@Transactional(readOnly = true)
class StockService(private val productRepository: ProductRepository) {

    /** Returns the existing products among [ids]; unknown ids are simply absent from the result. */
    fun findProducts(ids: Collection<Long>): List<ProductSnapshot> =
        productRepository.findAllById(ids).map { ProductSnapshot(it.id, it.unitPrice, it.unitWeightKg) }

    /**
     * Reserves the [quantities] (product id -> quantity) by atomic conditional decrements, within the caller's
     * transaction (C6, C12): on failure the exception rolls the whole transaction back. Products are updated by
     * ascending id, so that concurrent transactions lock them in the same order.
     *
     * @throws InsufficientStockException for the first product, by id, whose stock is insufficient
     */
    @Transactional(propagation = Propagation.MANDATORY)
    fun reserve(quantities: Map<Long, Int>) {
        quantities.toSortedMap().forEach { (productId, quantity) ->
            if (productRepository.decrementStock(productId, quantity) == 0) {
                val available = productRepository.findStockQuantity(productId) ?: 0
                throw InsufficientStockException(productId, quantity, available)
            }
        }
    }

    /**
     * Gives back the reserved [quantities] (product id -> quantity) by atomic increments, within the caller's
     * transaction (C16-L5): rolled back with it. Products are updated by ascending id, like the reservation.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    fun release(quantities: Map<Long, Int>) {
        quantities.toSortedMap().forEach { (productId, quantity) -> productRepository.incrementStock(productId, quantity) }
    }
}
