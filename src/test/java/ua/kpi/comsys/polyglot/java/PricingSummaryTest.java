package ua.kpi.comsys.polyglot.java;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class PricingSummaryTest {

    @Test
    void createsValidSummary() {
        var summary = new PricingSummary(2, new BigDecimal("10.50"), List.of("ALL"));

        assertEquals(2, summary.processedCount());
        assertEquals(new BigDecimal("10.50"), summary.totalCatalogValue());
        assertEquals(List.of("ALL"), summary.categories());
    }

    @Test
    void rejectsNegativeCount() {
        assertThrows(IllegalArgumentException.class,
                () -> new PricingSummary(-1, BigDecimal.ZERO, List.of()));
    }

    @Test
    void rejectsNegativeTotal() {
        assertThrows(IllegalArgumentException.class,
                () -> new PricingSummary(0, new BigDecimal("-0.01"), List.of()));
    }

    @Test
    void makesDefensiveImmutableCopy() {
        var categories = new ArrayList<>(List.of("a"));
        var summary = new PricingSummary(1, BigDecimal.ONE, categories);
        categories.add("b");

        assertEquals(List.of("a"), summary.categories());
        assertThrows(UnsupportedOperationException.class, () -> summary.categories().add("c"));
    }

    @Test
    void supportsRecordPatterns() {
        Object value = new PricingSummary(3, BigDecimal.TEN, List.of("ALL"));

        if (value instanceof PricingSummary(int count, BigDecimal total, var categories)) {
            assertEquals(3, count);
            assertEquals(BigDecimal.TEN, total);
            assertEquals(List.of("ALL"), categories);
        } else {
            throw new AssertionError("Record pattern did not match");
        }
    }
}
