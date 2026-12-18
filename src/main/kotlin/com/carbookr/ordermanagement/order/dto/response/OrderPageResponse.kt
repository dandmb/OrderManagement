package com.carbookr.ordermanagement.order.dto.response

/** One page of orders: `page` and `size` echo the request, even when the page is empty. */
data class OrderPageResponse(
    val content: List<OrderResponse>,
    val page: Int,
    val size: Int,
    val totalElements: Long,
    val totalPages: Long,
) {
    companion object {
        fun of(content: List<OrderResponse>, page: Int, size: Int, totalElements: Long) = OrderPageResponse(
            content = content,
            page = page,
            size = size,
            totalElements = totalElements,
            // Ceiling division: 0 when there is no order.
            totalPages = (totalElements + size - 1) / size,
        )
    }
}
