package ua.kpi.comsys.polyglot.java;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

/**
 * Результат пакетного розрахунку вартості каталогу.
 *
 * @param processedCount    кількість оброблених товарів
 * @param totalCatalogValue сумарна вартість (невід'ємна)
 * @param categories        категорії, що увійшли до розрахунку
 */
public record PricingSummary(
        int processedCount,
        BigDecimal totalCatalogValue,
        List<String> categories
) {
    /** Компактний конструктор: валідація та захисна копія вхідних даних. */
    public PricingSummary {
        if (processedCount < 0) {
            throw new IllegalArgumentException("Processed count must not be negative: " + processedCount);
        }
        Objects.requireNonNull(totalCatalogValue, "Total catalog value required");
        if (totalCatalogValue.signum() < 0) {
            throw new IllegalArgumentException("Total catalog value must not be negative: " + totalCatalogValue);
        }
        categories = List.copyOf(Objects.requireNonNull(categories, "Categories list required"));
    }
}
