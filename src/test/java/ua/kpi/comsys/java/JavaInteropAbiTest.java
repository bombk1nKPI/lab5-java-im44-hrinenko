package ua.kpi.comsys.java;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import ua.kpi.comsys.polyglot.java.JavaProductRepository;
import ua.kpi.comsys.polyglot.java.PricingSummary;
import ua.kpi.comsys.polyglot.java.ProductBatchQuery;
import ua.kpi.comsys.polyglot.kotlin.JavaProductRepositoryExtensionsKt;
import ua.kpi.comsys.polyglot.kotlin.ProductCatalogOptimizer;

/**
 * Перевіряє Kotlin ABI з боку Java: код цього класу компілюється лише тоді,
 * коли Kotlin згенерував статичні методи, перевантаження та класи *Kt.
 */
class JavaInteropAbiTest {

    private final JavaProductRepository repo = new JavaProductRepository();

    @Test
    void extensionFunctionIsStaticMethodOfKtClass() throws NoSuchMethodException {
        assertEquals("<< STORE: KPI-COMSYS-MAIN >>", JavaProductRepositoryExtensionsKt.storeHeader(repo));

        Method method = JavaProductRepositoryExtensionsKt.class.getMethod("storeHeader", JavaProductRepository.class);
        assertTrue(Modifier.isStatic(method.getModifiers()));
    }

    @Test
    void jvmNameAndOverloadsOnExtension() {
        assertEquals(new BigDecimal("1899.50"), JavaProductRepositoryExtensionsKt.findPriceOrDefault(repo, 2L));
        assertEquals(BigDecimal.TEN, JavaProductRepositoryExtensionsKt.findPriceOrDefault(repo, 404L));
        assertEquals(BigDecimal.ONE, JavaProductRepositoryExtensionsKt.findPriceOrDefault(repo, 404L, BigDecimal.ONE));
    }

    @Test
    void factoryAndStaticFacadeAreCallableWithoutCompanion() throws NoSuchMethodException {
        try (ProductCatalogOptimizer service = ProductCatalogOptimizer.create(repo)) {
            assertEquals(1, service.calculateBatchValueAsync(List.of(404L)).join().processedCount());
        }
        PricingSummary summary = ProductCatalogOptimizer.calculateBatchValueAsync(repo, List.of(404L)).join();
        assertEquals(BigDecimal.TEN, summary.totalCatalogValue());

        assertTrue(Modifier.isStatic(ProductCatalogOptimizer.class.getMethod("create", JavaProductRepository.class)
                .getModifiers()));
        assertTrue(Modifier.isStatic(ProductCatalogOptimizer.class
                .getMethod("calculateBatchValueAsync", JavaProductRepository.class, List.class).getModifiers()));
        assertEquals("ALL", ProductCatalogOptimizer.DEFAULT_CATEGORY);
    }

    @Test
    void jvmOverloadsGenerateAllFacadeVariants() {
        try (var service = ProductCatalogOptimizer.create(repo)) {
            CompletableFuture<PricingSummary> one = service.calculateBatchValueAsync(List.of(404L));
            CompletableFuture<PricingSummary> two = service.calculateBatchValueAsync(List.of(404L), BigDecimal.ONE);
            CompletableFuture<PricingSummary> three =
                    service.calculateBatchValueAsync(List.of(404L), BigDecimal.ONE, "custom");
            CompletableFuture<PricingSummary> record =
                    service.calculateBatchValueAsync(new ProductBatchQuery(List.of(404L), "record"));

            assertEquals(BigDecimal.TEN, one.join().totalCatalogValue());
            assertEquals(BigDecimal.ONE, two.join().totalCatalogValue());
            assertEquals(List.of("custom"), three.join().categories());
            assertEquals(List.of("record"), record.join().categories());
        }
    }

    @Test
    void throwsAnnotationDeclaresIllegalArgumentException() throws NoSuchMethodException {
        Method facade = ProductCatalogOptimizer.class.getMethod("calculateBatchValueAsync", List.class);
        assertTrue(Arrays.asList(facade.getExceptionTypes()).contains(IllegalArgumentException.class),
                "@Throws must add IllegalArgumentException to the throws clause");

        try (var service = ProductCatalogOptimizer.create(repo)) {
            assertThrows(IllegalArgumentException.class, () -> service.calculateBatchValueAsync(List.of()));
        }
    }

    @Test
    void mainRunsEndToEnd() {
        HybridApp.main(new String[0]);
    }
}
