package ua.kpi.comsys.polyglot.kotlin

import java.math.BigDecimal
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.future.future
import kotlinx.coroutines.isActive
import kotlinx.coroutines.runInterruptible
import ua.kpi.comsys.polyglot.java.JavaProductRepository
import ua.kpi.comsys.polyglot.java.PricingSummary
import ua.kpi.comsys.polyglot.java.ProductBatchQuery

/**
 * Сервіс аналітики каталогу: паралельно отримує ціни товарів із [JavaProductRepository]
 * і рахує сумарну вартість пакета.
 *
 * Кожен запит до репозиторію виконується в окремій корутині на диспатчері поверх
 * віртуальних потоків Java 25, тому блокуючі виклики (I/O 150-250 мс) не займають
 * платформні потоки, а пакет із N товарів обробляється приблизно за час одного запиту.
 *
 * Клас реалізує [AutoCloseable] і в Java використовується в try-with-resources.
 */
class ProductCatalogOptimizer(
    private val repository: JavaProductRepository,
) : AutoCloseable {

    /** Диспатчер корутин поверх віртуальних потоків (Project Loom): одна задача - один virtual thread. */
    private val loomDispatcher: ExecutorCoroutineDispatcher =
        Executors.newVirtualThreadPerTaskExecutor().asCoroutineDispatcher()

    /**
     * Scope для корутин, запущених фасадними методами для Java.
     * [SupervisorJob]: помилка одного запиту не скасовує інші запити цього сервісу.
     */
    private val facadeScope = CoroutineScope(
        SupervisorJob() + loomDispatcher + CoroutineName("ProductCatalogOptimizer"),
    )

    /**
     * Паралельно отримує ціни для всіх `query.productIds()` і повертає підсумок.
     *
     * Для кожного id запускається `async` на [loomDispatcher]; якщо репозиторій
     * повертає `null` (невідомий товар), береться [defaultPrice].
     * `coroutineScope` гарантує structured concurrency: якщо одна підзадача падає,
     * решта скасовуються, а виняток передається викликачу.
     *
     * @throws IllegalArgumentException якщо [defaultPrice] від'ємна
     */
    suspend fun calculateBatchValue(
        query: ProductBatchQuery,
        defaultPrice: BigDecimal,
    ): PricingSummary = coroutineScope {
        requireValidDefaultPrice(defaultPrice)

        val prices: List<BigDecimal> = query.productIds()
            .map { productId -> async(loomDispatcher) { resolvePrice(productId, defaultPrice) } }
            .awaitAll()

        val sum = prices.fold(BigDecimal.ZERO, BigDecimal::add)
        PricingSummary(prices.size, sum, listOf(query.categoryFilter()))
    }

    /**
     * Java-фасад над [calculateBatchValue] для готового запиту-record'а.
     *
     *     CompletableFuture<PricingSummary> f = service.calculateBatchValueAsync(query);
     *
     * @throws IllegalArgumentException якщо [defaultPrice] від'ємна (кидається одразу, до запуску обчислень)
     * @throws IllegalStateException якщо сервіс уже закрито
     */
    @JvmOverloads
    @Throws(IllegalArgumentException::class, IllegalStateException::class)
    fun calculateBatchValueAsync(
        query: ProductBatchQuery,
        defaultPrice: BigDecimal = BigDecimal.TEN,
    ): CompletableFuture<PricingSummary> {
        requireValidDefaultPrice(defaultPrice)
        check(facadeScope.isActive) { "ProductCatalogOptimizer is closed" }
        return facadeScope.future { calculateBatchValue(query, defaultPrice) }
    }

    /**
     * Java-фасад над [calculateBatchValue]: приймає список id і повертає [CompletableFuture].
     *
     * Завдяки `@JvmOverloads` у Java доступні перевантаження:
     *
     *     service.calculateBatchValueAsync(ids);                                // defaultPrice = 10, category = "ALL"
     *     service.calculateBatchValueAsync(ids, BigDecimal.ONE);                // category = "ALL"
     *     service.calculateBatchValueAsync(ids, BigDecimal.ONE, "electronics");
     *
     * @throws IllegalArgumentException якщо список порожній, містить недодатні id,
     *   категорія порожня або [defaultPrice] від'ємна (кидається одразу)
     * @throws IllegalStateException якщо сервіс уже закрито
     */
    @JvmOverloads
    @Throws(IllegalArgumentException::class, IllegalStateException::class)
    fun calculateBatchValueAsync(
        productIds: List<Long>,
        defaultPrice: BigDecimal = BigDecimal.TEN,
        categoryFilter: String = DEFAULT_CATEGORY,
    ): CompletableFuture<PricingSummary> =
        calculateBatchValueAsync(ProductBatchQuery(productIds, categoryFilter), defaultPrice)

    /** Скасовує незавершені фасадні обчислення і зупиняє executor віртуальних потоків. */
    override fun close() {
        facadeScope.cancel("ProductCatalogOptimizer closed")
        loomDispatcher.close()
    }

    /**
     * Ціна одного товару. `runInterruptible` виконує блокуючий Java-виклик так, що
     * скасування корутини перериває потік (і `Thread.sleep` у репозиторії).
     *
     * `findBasePrice` розмічений JSpecify `@Nullable`, тому Kotlin бачить тип `BigDecimal?`
     * і без оператора Елвіса цей код не скомпілюється.
     */
    private suspend fun resolvePrice(productId: Long, defaultPrice: BigDecimal): BigDecimal =
        runInterruptible { repository.findBasePrice(productId) } ?: defaultPrice

    companion object {
        /** Категорія за замовчуванням. У Java: `ProductCatalogOptimizer.DEFAULT_CATEGORY`. */
        const val DEFAULT_CATEGORY: String = "ALL"

        /** Фабрика. У Java: `ProductCatalogOptimizer.create(repo)`, без `.Companion`. */
        @JvmStatic
        fun create(repository: JavaProductRepository): ProductCatalogOptimizer =
            ProductCatalogOptimizer(repository)

        /**
         * Статичний one-shot фасад: створює сервіс, рахує пакет і закриває сервіс
         * після завершення future.
         *
         *     ProductCatalogOptimizer.calculateBatchValueAsync(repo, List.of(1L, 2L));
         *
         * @throws IllegalArgumentException якщо вхідні параметри некоректні (кидається одразу)
         */
        @JvmStatic
        @JvmOverloads
        @Throws(IllegalArgumentException::class)
        fun calculateBatchValueAsync(
            repository: JavaProductRepository,
            productIds: List<Long>,
            defaultPrice: BigDecimal = BigDecimal.TEN,
            categoryFilter: String = DEFAULT_CATEGORY,
        ): CompletableFuture<PricingSummary> {
            val optimizer = ProductCatalogOptimizer(repository)
            return try {
                optimizer.calculateBatchValueAsync(productIds, defaultPrice, categoryFilter)
                    .whenComplete { _, _ -> optimizer.close() }
            } catch (e: RuntimeException) {
                optimizer.close()
                throw e
            }
        }

        private fun requireValidDefaultPrice(defaultPrice: BigDecimal) {
            require(defaultPrice.signum() >= 0) { "Default price must not be negative: $defaultPrice" }
        }
    }
}
