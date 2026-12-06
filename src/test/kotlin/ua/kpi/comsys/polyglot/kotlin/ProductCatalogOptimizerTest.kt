package ua.kpi.comsys.polyglot.kotlin

import java.math.BigDecimal
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.TimeUnit
import kotlin.time.measureTimedValue
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import ua.kpi.comsys.polyglot.java.JavaProductRepository
import ua.kpi.comsys.polyglot.java.ProductBatchQuery

@Timeout(value = 10, unit = TimeUnit.SECONDS)
class ProductCatalogOptimizerTest {

    private val repository = JavaProductRepository()
    private val optimizer = ProductCatalogOptimizer(repository)

    @AfterEach
    fun tearDown() = optimizer.close()

    @Test
    fun `sums prices of known products`() = runBlocking {
        val summary = optimizer.calculateBatchValue(
            ProductBatchQuery(listOf(1L, 2L, 3L), "electronics"),
            BigDecimal.ZERO,
        )

        assertEquals(3, summary.processedCount())
        assertEquals(BigDecimal("45798.49"), summary.totalCatalogValue())
        assertEquals(listOf("electronics"), summary.categories())
    }

    @Test
    fun `uses default price when repository returns null`() = runBlocking {
        val summary = optimizer.calculateBatchValue(
            ProductBatchQuery(listOf(1L, 404L, 405L), "mixed"),
            BigDecimal("100"),
        )

        assertEquals(3, summary.processedCount())
        assertEquals(BigDecimal("43199.00"), summary.totalCatalogValue())
    }

    @Test
    fun `processes products in parallel`() = runBlocking {
        val ids = (1L..20L).toList()

        val (summary, elapsed) = measureTimedValue {
            optimizer.calculateBatchValue(ProductBatchQuery(ids, "bulk"), BigDecimal.ONE)
        }

        assertEquals(20, summary.processedCount())
        // Послідовно це щонайменше 20 * 150 мс = 3000 мс; паралельно - близько 250 мс
        assertTrue(elapsed.inWholeMilliseconds < 1500, "Batch took $elapsed, expected parallel execution")
    }

    @Test
    fun `runs repository calls on virtual threads`() = runBlocking {
        val threads = ConcurrentLinkedQueue<Thread>()
        val recordingRepository = object : JavaProductRepository() {
            override fun findBasePrice(productId: Long): BigDecimal? {
                threads += Thread.currentThread()
                return super.findBasePrice(productId)
            }
        }

        ProductCatalogOptimizer(recordingRepository).use { service ->
            service.calculateBatchValue(ProductBatchQuery(listOf(1L, 2L, 3L, 4L), "loom"), BigDecimal.ONE)
        }

        assertEquals(4, threads.size)
        assertTrue(threads.all { it.isVirtual }, "All lookups must run on virtual threads: $threads")
        assertTrue(threads.distinct().size > 1, "Lookups must run concurrently on different threads")
    }

    @Test
    fun `rejects negative default price`() {
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking {
                optimizer.calculateBatchValue(ProductBatchQuery(listOf(1L), "x"), BigDecimal("-1"))
            }
        }
    }

    @Test
    fun `async facade applies default arguments`() {
        val summary = optimizer.calculateBatchValueAsync(listOf(404L)).join()

        assertEquals(1, summary.processedCount())
        assertEquals(BigDecimal.TEN, summary.totalCatalogValue())
        assertEquals(listOf(ProductCatalogOptimizer.DEFAULT_CATEGORY), summary.categories())
    }

    @Test
    fun `async facade accepts explicit arguments`() {
        val summary = optimizer.calculateBatchValueAsync(listOf(3L, 404L), BigDecimal.ONE, "accessories").join()

        assertEquals(BigDecimal("900.99"), summary.totalCatalogValue())
        assertEquals(listOf("accessories"), summary.categories())
    }

    @Test
    fun `async facade accepts record query`() {
        val summary = optimizer.calculateBatchValueAsync(ProductBatchQuery(listOf(6L), "hubs")).join()

        assertEquals(BigDecimal("649.90"), summary.totalCatalogValue())
        assertEquals(listOf("hubs"), summary.categories())
    }

    @Test
    fun `async facade validates input synchronously`() {
        assertThrows(IllegalArgumentException::class.java) { optimizer.calculateBatchValueAsync(emptyList()) }
        assertThrows(IllegalArgumentException::class.java) { optimizer.calculateBatchValueAsync(listOf(-1L)) }
        assertThrows(IllegalArgumentException::class.java) {
            optimizer.calculateBatchValueAsync(listOf(1L), BigDecimal("-0.01"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            optimizer.calculateBatchValueAsync(listOf(1L), BigDecimal.ONE, " ")
        }
    }

    @Test
    fun `static facade computes and releases service`() {
        val summary = ProductCatalogOptimizer.calculateBatchValueAsync(repository, listOf(2L, 404L)).join()

        assertEquals(BigDecimal("1909.50"), summary.totalCatalogValue())
    }

    @Test
    fun `closed service rejects new requests`() {
        val service = ProductCatalogOptimizer.create(repository)
        service.close()

        assertThrows(IllegalStateException::class.java) { service.calculateBatchValueAsync(listOf(1L)) }
    }
}
