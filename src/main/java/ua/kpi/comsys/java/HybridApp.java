package ua.kpi.comsys.java;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import ua.kpi.comsys.polyglot.java.JavaProductRepository;
import ua.kpi.comsys.polyglot.java.PricingSummary;
import ua.kpi.comsys.polyglot.java.ProductBatchQuery;
import ua.kpi.comsys.polyglot.kotlin.JavaProductRepositoryExtensionsKt;
import ua.kpi.comsys.polyglot.kotlin.ProductCatalogOptimizer;

/**
 * Java 25 клієнт, що демонструє двосторонній інтероп із Kotlin-сервісом:
 * extension-функції як статичні методи {@code *Kt}, фабрику {@code @JvmStatic},
 * перевантаження {@code @JvmOverloads}, {@code CompletableFuture}-фасад,
 * передачу records через межу мов і обробку винятків з {@code @Throws}.
 */
public class HybridApp {

    /** id 404 і 405 відсутні в каталозі: репозиторій поверне null, а Kotlin підставить defaultPrice. */
    private static final List<Long> PRODUCT_IDS = List.of(1L, 2L, 3L, 4L, 5L, 6L, 404L, 405L);

    public static void main(String[] args) {
        System.out.println("=== Java 25 - Kotlin Polyglot Interop Application ===");

        // 1. Java-репозиторій
        var repo = new JavaProductRepository();

        // 2. Kotlin extension-функція, викликана як статичний метод згенерованого класу *Kt
        String badge = JavaProductRepositoryExtensionsKt.storeHeader(repo);
        System.out.println("Extension Result: " + badge);

        // 3. Kotlin-сервіс: фабрика @JvmStatic, без ProductCatalogOptimizer.Companion
        try (var service = ProductCatalogOptimizer.create(repo)) {

            // 4. Асинхронний фасад: defaultPrice і categoryFilter беруться за замовчуванням (@JvmOverloads)
            long start = System.nanoTime();
            CompletableFuture<PricingSummary> future = service.calculateBatchValueAsync(PRODUCT_IDS);

            var result = future.join();
            long elapsedMs = (System.nanoTime() - start) / 1_000_000;
            System.out.println("Processed result; " + result);
            System.out.printf("  %d lookups x 150-250 ms finished in %d ms (parallel on virtual threads)%n",
                    PRODUCT_IDS.size(), elapsedMs);

            demonstrateRecordsAcrossBoundary(service);
            demonstrateExplicitArguments(service);
            demonstrateCheckedContract(service);
        }

        demonstrateStaticFacade(repo);
        demonstrateNullableExtensions(repo);
    }

    /** Java record -> Kotlin -> Java record; розбір результату через record pattern (Java 21+). */
    private static void demonstrateRecordsAcrossBoundary(ProductCatalogOptimizer service) {
        var query = new ProductBatchQuery(List.of(1L, 4L), "laptops-and-monitors");
        PricingSummary summary = service.calculateBatchValueAsync(query).join();

        if (summary instanceof PricingSummary(int count, BigDecimal total, List<String> categories)) {
            System.out.printf("Record query: %d items, total %s UAH, categories %s%n", count, total, categories);
        }
    }

    /** Усі параметри передано явно: третє перевантаження, згенероване @JvmOverloads. */
    private static void demonstrateExplicitArguments(ProductCatalogOptimizer service) {
        PricingSummary summary = service
                .calculateBatchValueAsync(List.of(3L, 404L), new BigDecimal("99.99"), "accessories")
                .join();
        System.out.println("Explicit arguments: " + summary);
    }

    /** IllegalArgumentException оголошено у throws завдяки @Throws і кидається одразу при виклику. */
    private static void demonstrateCheckedContract(ProductCatalogOptimizer service) {
        try {
            service.calculateBatchValueAsync(List.of());
        } catch (IllegalArgumentException e) {
            System.out.println("Validation error (empty batch): " + e.getMessage());
        }
        try {
            service.calculateBatchValueAsync(List.of(1L), new BigDecimal("-1"));
        } catch (IllegalArgumentException e) {
            System.out.println("Validation error (negative price): " + e.getMessage());
        }
    }

    /** Статичний метод companion object (@JvmStatic + @JvmOverloads) із дефолтними параметрами. */
    private static void demonstrateStaticFacade(JavaProductRepository repo) {
        PricingSummary summary = ProductCatalogOptimizer.calculateBatchValueAsync(repo, List.of(5L, 6L)).join();
        System.out.println("Static facade (category " + ProductCatalogOptimizer.DEFAULT_CATEGORY + "): " + summary);
    }

    /** Extension-функції з обробкою null на боці Kotlin; одна з них перейменована через @JvmName. */
    private static void demonstrateNullableExtensions(JavaProductRepository repo) {
        System.out.println("Price #2 or default: " + JavaProductRepositoryExtensionsKt.findPriceOrDefault(repo, 2L));
        System.out.println("Price #404 or default: "
                + JavaProductRepositoryExtensionsKt.findPriceOrDefault(repo, 404L, BigDecimal.ZERO));
        System.out.println("Describe: " + JavaProductRepositoryExtensionsKt.describePrice(repo, 404L));
    }
}
