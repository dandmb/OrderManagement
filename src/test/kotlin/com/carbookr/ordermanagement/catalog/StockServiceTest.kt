package com.carbookr.ordermanagement.catalog

import com.carbookr.ordermanagement.support.TestData
import com.carbookr.ordermanagement.support.TestcontainersConfiguration
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.transaction.IllegalTransactionStateException

@SpringBootTest
@Import(TestcontainersConfiguration::class)
class StockServiceTest {

    @Autowired
    private lateinit var stockService: StockService

    @Autowired
    private lateinit var jdbc: JdbcClient

    private val data by lazy { TestData(jdbc) }

    @AfterEach
    fun tearDown() = data.deleteCreated()

    @Test
    fun `reserving outside of a caller transaction is refused and leaves the stock untouched`() {
        val product = data.createProduct("10.00", "0.100", stock = 5)

        assertThatThrownBy { stockService.reserve(product, 1) }
            .isInstanceOf(IllegalTransactionStateException::class.java)
        assertThat(data.stockOf(product)).isEqualTo(5)
    }
}
