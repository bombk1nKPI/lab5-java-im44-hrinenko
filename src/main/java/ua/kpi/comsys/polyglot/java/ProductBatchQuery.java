package ua.kpi.comsys.polyglot.java;

import java.util.List;
import java.util.Objects;

/**
 * Запит на пакетну обробку товарів каталогу.
 *
 * @param productIds     ідентифікатори товарів (непорожній список додатних id)
 * @param categoryFilter категорія, до якої належить пакет (непорожній рядок)
 */
public record ProductBatchQuery(
        List<Long> productIds,
        String categoryFilter
) {
    /** Компактний конструктор: валідація та захисна копія вхідних даних. */
    public ProductBatchQuery {
        Objects.requireNonNull(productIds, "Product IDs list required");
        Objects.requireNonNull(categoryFilter, "Category filter required");

        // List.copyOf робить незмінну копію та відхиляє null-елементи
        productIds = List.copyOf(productIds);
        if (productIds.isEmpty()) {
            throw new IllegalArgumentException("Product IDs list must not be empty");
        }
        for (long id : productIds) {
            if (id <= 0) {
                throw new IllegalArgumentException("Product ID must be positive: " + id);
            }
        }
        if (categoryFilter.isBlank()) {
            throw new IllegalArgumentException("Category filter must not be blank");
        }
    }
}
