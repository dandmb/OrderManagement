package com.carbookr.ordermanagement.catalog

import com.carbookr.ordermanagement.support.TestData
import com.carbookr.ordermanagement.support.TestcontainersConfiguration
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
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

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = ["reserve", "release"])
    fun `reserving or releasing outside of a caller transaction is refused and leaves the stock untouched`(operation: String) {
        val product = data.createProduct("10.00", "0.100", stock = 5)
        val quantities = mapOf(product to 1)

        val call = { if (operation == "reserve") stockService.reserve(quantities) else stockService.release(quantities) }

        assertThatThrownBy(call).isInstanceOf(IllegalTransactionStateException::class.java)
        assertThat(data.stockOf(product)).isEqualTo(5)
    }

    /** Ids of [products] in the order this transaction updated them: `cmin` of an updated row is its statement number. */
    private fun idsInWriteOrder(products: List<Long>) =
        jdbc.sql("SELECT id FROM product WHERE id IN (:ids) ORDER BY cmin::text::int")
            .param("ids", products)
            .query(Long::class.java)
            .list()

    // --- Reservation (C6) ----------------------------------------------------------------------------------------

    @Test
    fun `reserving takes exactly the given quantity of each product`() {
        val productA = data.createProduct("10.00", "0.100", stock = 8)
        val productB = data.createProduct("10.00", "0.100", stock = 5)

        transactionTemplate.executeWithoutResult { stockService.reserve(mapOf(productA to 2, productB to 5)) }

        assertThat(data.stockOf(productA)).isEqualTo(6)
        assertThat(data.stockOf(productB)).isZero()
    }

    @Test
    fun `reserving more than the stock is refused with the quantity available`() {
        val product = data.createProduct("10.00", "0.100", stock = 3)

        assertThatThrownBy { transactionTemplate.executeWithoutResult { stockService.reserve(mapOf(product to 4)) } }
            .isInstanceOfSatisfying(InsufficientStockException::class.java) {
                assertThat(listOf(it.productId, it.requestedQuantity, it.availableQuantity)).containsExactly(product, 4, 3)
            }
        assertThat(data.stockOf(product)).isEqualTo(3)
    }

    /** Products are updated, hence locked, by ascending id whatever the order of the map (C6): no deadlock cycle. */
    @Test
    fun `products are reserved by ascending id whatever the order of the given map`() {
        val low = data.createProduct("10.00", "0.100", stock = 1)
        val middle = data.createProduct("10.00", "0.100", stock = 1)
        val high = data.createProduct("10.00", "0.100", stock = 1)

        val writeOrder = transactionTemplate.execute {
            stockService.reserve(linkedMapOf(high to 1, low to 1, middle to 1))
            idsInWriteOrder(listOf(low, middle, high))
        }

        assertThat(writeOrder).containsExactly(low, middle, high)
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
    fun `a release is rolled back with the caller transaction`() {
        val product = data.createProduct("10.00", "0.100", stock = 5)

        transactionTemplate.executeWithoutResult { status ->
            stockService.release(mapOf(product to 3))
            status.setRollbackOnly()
        }

        assertThat(data.stockOf(product)).isEqualTo(5)
    }

    /** Same order as the reservation (C6): concurrent reservations and releases lock products in one order. */
    @Test
    fun `products are released by ascending id whatever the order of the given map`() {
        val low = data.createProduct("10.00", "0.100", stock = 1)
        val middle = data.createProduct("10.00", "0.100", stock = 1)
        val high = data.createProduct("10.00", "0.100", stock = 1)

        val writeOrder = transactionTemplate.execute {
            stockService.release(linkedMapOf(high to 1, low to 1, middle to 1))
            idsInWriteOrder(listOf(low, middle, high))
        }

        assertThat(writeOrder).containsExactly(low, middle, high)
    }
}
