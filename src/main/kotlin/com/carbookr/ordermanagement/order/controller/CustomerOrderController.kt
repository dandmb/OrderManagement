package com.carbookr.ordermanagement.order.controller

import com.carbookr.ordermanagement.order.dto.CustomerOrdersQuery
import com.carbookr.ordermanagement.order.dto.OrderPageResponse
import com.carbookr.ordermanagement.order.service.OrderService
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.media.Schema
import org.springframework.core.ResolvableType
import org.springframework.core.convert.support.DefaultConversionService
import org.springframework.validation.BindException
import org.springframework.validation.DataBinder
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

/** Orders seen from their customer: served by the order module, the customer module knows nothing about orders. */
@RestController
class CustomerOrderController(
    private val orderService: OrderService,
    private val validator: LocalValidatorFactoryBean,
) {

    /**
     * Inputs are taken raw from their only allowed source (id from the path, page and size from the query string):
     * the MVC model attribute binding would also read them from any query parameter, path variable or header.
     */
    @GetMapping("/customers/{id}/orders")
    fun listCustomerOrders(
        @Parameter(description = "Customer id", schema = Schema(type = "integer", format = "int64"))
        @PathVariable id: String,
        @Parameter(description = "Page number, from 0", schema = Schema(type = "integer", format = "int32", example = "0"))
        @RequestParam(required = false) page: String?,
        @Parameter(description = "Page size, from 1 to 100", schema = Schema(type = "integer", format = "int32", example = "20"))
        @RequestParam(required = false) size: String?,
    ): OrderPageResponse {
        val query = bind(mapOf("id" to id, "page" to page, "size" to size))
        return orderService.listCustomerOrders(query.id, query.page, query.size)
    }

    /**
     * Converts then validates every input in one pass, so that every invalid one is reported at once (Q7),
     * whether out of bounds or not a number. The bean validator skips the fields that could not be converted.
     */
    private fun bind(values: Map<String, String?>): CustomerOrdersQuery {
        val binder = DataBinder(null, "customerOrdersQuery")
        binder.setTargetType(ResolvableType.forClass(CustomerOrdersQuery::class.java))
        binder.conversionService = DefaultConversionService.getSharedInstance()
        binder.validator = validator
        binder.construct(
            object : DataBinder.ValueResolver {
                override fun resolveValue(name: String, type: Class<*>): Any? = values[name]

                override fun getNames(): Set<String> = values.keys
            },
        )
        binder.validate()
        val target = binder.target
        if (binder.bindingResult.hasErrors() || target !is CustomerOrdersQuery) throw BindException(binder.bindingResult)
        return target
    }
}
