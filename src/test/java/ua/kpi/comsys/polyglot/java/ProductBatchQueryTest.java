package ua.kpi.comsys.polyglot.java;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class ProductBatchQueryTest {

    @Test
    void createsValidQuery() {
        var query = new ProductBatchQuery(List.of(1L, 2L), "electronics");

        assertEquals(List.of(1L, 2L), query.productIds());
        assertEquals("electronics", query.categoryFilter());
    }

    @Test
    void rejectsNullProductIds() {
        var ex = assertThrows(NullPointerException.class, () -> new ProductBatchQuery(nullValue(), "x"));
        assertEquals("Product IDs list required", ex.getMessage());
    }

    @Test
    void rejectsNullCategory() {
        var ex = assertThrows(NullPointerException.class, () -> new ProductBatchQuery(List.of(1L), nullValue()));
        assertEquals("Category filter required", ex.getMessage());
    }

    @Test
    void rejectsNullElements() {
        List<Long> ids = Arrays.asList(1L, null);
        assertThrows(NullPointerException.class, () -> new ProductBatchQuery(ids, "x"));
    }

    @Test
    void rejectsEmptyIds() {
        assertThrows(IllegalArgumentException.class, () -> new ProductBatchQuery(List.of(), "x"));
    }

    @Test
    void rejectsNonPositiveIds() {
        assertThrows(IllegalArgumentException.class, () -> new ProductBatchQuery(List.of(1L, 0L), "x"));
        assertThrows(IllegalArgumentException.class, () -> new ProductBatchQuery(List.of(-5L), "x"));
    }

    @Test
    void rejectsBlankCategory() {
        assertThrows(IllegalArgumentException.class, () -> new ProductBatchQuery(List.of(1L), "  "));
    }

    @Test
    void makesDefensiveImmutableCopy() {
        var source = new ArrayList<>(List.of(1L, 2L));
        var query = new ProductBatchQuery(source, "x");
        source.add(3L);

        assertEquals(List.of(1L, 2L), query.productIds());
        assertThrows(UnsupportedOperationException.class, () -> query.productIds().add(4L));
    }

    @Test
    void hasValueSemantics() {
        assertEquals(
                new ProductBatchQuery(List.of(1L), "x"),
                new ProductBatchQuery(new ArrayList<>(List.of(1L)), "x"));
    }

    /** Обхід null-контракту @NullMarked: імітує некоректний виклик з коду без розмітки. */
    @SuppressWarnings({"unchecked", "DataFlowIssue"})
    private static <T> T nullValue() {
        return (T) null;
    }
}
