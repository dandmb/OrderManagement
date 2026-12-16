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
import org.springframework.transaction.support.TransactionTemplate

@SpringBootTest
@Import(TestcontainersConfiguration::class)
class StockServiceTest {

    @Autowired
    private lateinit var stockService: StockService

    @Autowired
    private lateinit var jdbc: JdbcClient

    @Autowired
    private lateinit var transactionTemplate: TransactionTemplate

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

    // --- Release (C16-L5) ----------------------------------------------------------------------------------------

    @Test
    fun `releasing gives back exactly the given quantity of each product`() {
        val productA = data.createProduct("10.00", "0.100", stock = 8)
        val productB = data.createProduct("10.00", "0.100", stock = 0)

        transactionTemplate.executeWithoutResult { stockService.release(mapOf(productA to 2, productB to 5)) }

        assertThat(data.stockOf(productA)).isEqualTo(10)
        assertThat(data.stockOf(productB)).isEqualTo(5)
    }

    @Test
    fun `releasing outside of a caller transaction is refused and leaves the stock untouched`() {
        val product = data.createProduct("10.00", "0.100", stock = 5)

        assertThatThrownBy { stockService.release(mapOf(product to 1)) }
            .isInstanceOf(IllegalTransactionStateException::class.java)
        assertThat(data.stockOf(product)).isEqualTo(5)
    }

    @Test
    fun `a release is rolled back with the caller transaction`() {
        val product = data.createProduct("10.00", "0.100", stock = 5)

        transactionTemplate.executeWithoutResult { status ->
            stockService.release(mapOf(product to 3))
            status.setRollbackOnly()
        }

        assertThat(data.stockOf(product)).isEqualTo(5)
    }

    /**
     * Products are updated, hence locked, by ascending id whatever the order of the map, like the reservation (C6):
     * no deadlock cycle. Within one transaction, PostgreSQL numbers each statement; `cmin` of an updated row is the
     * number of the statement that wrote it, read here in the same transaction.
     */
    @Test
    fun `products are released by ascending id whatever the order of the given map`() {
        val low = data.createProduct("10.00", "0.100", stock = 1)
        val middle = data.createProduct("10.00", "0.100", stock = 1)
        val high = data.createProduct("10.00", "0.100", stock = 1)

        val idsInWriteOrder = transactionTemplate.execute {
            stockService.release(linkedMapOf(high to 1, low to 1, middle to 1))
            jdbc.sql("SELECT id FROM product WHERE id IN (:ids) ORDER BY cmin::text::int")
                .param("ids", listOf(low, middle, high))
                .query(Long::class.java)
                .list()
        }

        assertThat(idsInWriteOrder).containsExactly(low, middle, high)
    }
}
