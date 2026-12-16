package com.carbookr.ordermanagement.shared.exception

import com.carbookr.ordermanagement.catalog.InsufficientStockException
import com.carbookr.ordermanagement.order.entity.OrderStatus
import com.carbookr.ordermanagement.order.exception.CancellationWindowExpiredException
import com.carbookr.ordermanagement.order.exception.CustomerNotFoundException
import com.carbookr.ordermanagement.order.exception.InvalidOrderStatusException
import com.carbookr.ordermanagement.order.exception.OrderNotFoundException
import com.carbookr.ordermanagement.order.exception.ReservationExpiredException
import com.carbookr.ordermanagement.order.exception.UnknownCustomerException
import com.carbookr.ordermanagement.order.exception.UnknownProductException
import com.carbookr.ordermanagement.shared.BusinessException
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider
import org.springframework.core.type.filter.AssignableTypeFilter
import org.springframework.http.HttpStatus
import java.time.Instant

class BusinessStatusesTest {

    /** One instance of every concrete business exception, with its expected HTTP status. */
    private val expectedStatuses: Map<BusinessException, HttpStatus> = mapOf(
        OrderNotFoundException(1) to HttpStatus.NOT_FOUND,
        CustomerNotFoundException(1) to HttpStatus.NOT_FOUND,
        UnknownCustomerException(1) to HttpStatus.UNPROCESSABLE_CONTENT,
        UnknownProductException(1) to HttpStatus.UNPROCESSABLE_CONTENT,
        InsufficientStockException(1, 2, 1) to HttpStatus.CONFLICT,
        ReservationExpiredException(1, Instant.EPOCH) to HttpStatus.CONFLICT,
        CancellationWindowExpiredException(1, Instant.EPOCH) to HttpStatus.CONFLICT,
        InvalidOrderStatusException(1, OrderStatus.CANCELLED, "not allowed") to HttpStatus.CONFLICT,
    )

    @Test
    fun `every concrete business exception of the code base is listed in this test`() {
        val scanner = ClassPathScanningCandidateComponentProvider(false)
        scanner.addIncludeFilter(AssignableTypeFilter(BusinessException::class.java))

        val concreteClasses = scanner.findCandidateComponents("com.carbookr.ordermanagement").map { it.beanClassName }

        assertThat(concreteClasses).containsExactlyInAnyOrderElementsOf(expectedStatuses.keys.map { it.javaClass.name })
    }

    @Test
    fun `every business code is mapped to its HTTP status`() {
        expectedStatuses.forEach { (exception, status) ->
            assertThat(ApiExceptionHandler.BUSINESS_STATUSES[exception.code]).describedAs(exception.code).isEqualTo(status)
        }
    }

    @Test
    fun `no HTTP status is mapped to a code without business exception`() {
        assertThat(ApiExceptionHandler.BUSINESS_STATUSES.keys).containsExactlyInAnyOrderElementsOf(expectedStatuses.keys.map { it.code })
    }
}
