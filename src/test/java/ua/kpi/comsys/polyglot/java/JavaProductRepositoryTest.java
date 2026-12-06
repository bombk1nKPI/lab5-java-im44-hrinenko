package ua.kpi.comsys.polyglot.java;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.concurrent.CancellationException;
import org.junit.jupiter.api.Test;

class JavaProductRepositoryTest {

    private final JavaProductRepository repository = new JavaProductRepository();

    @Test
    void returnsPriceForKnownProduct() {
        assertEquals(new BigDecimal("42999.00"), repository.findBasePrice(1L));
        assertEquals(new BigDecimal("649.90"), repository.findBasePrice(6L));
    }

    @Test
    void returnsNullForUnknownProduct() {
        assertNull(repository.findBasePrice(404L));
    }

    @Test
    void imitatesIoDelay() {
        long start = System.nanoTime();
        repository.findBasePrice(1L);
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;

        assertTrue(elapsedMs >= JavaProductRepository.MIN_DELAY_MS,
                "Expected delay >= " + JavaProductRepository.MIN_DELAY_MS + " ms, got " + elapsedMs);
    }

    @Test
    void returnsStoreLocation() {
        assertEquals("KPI-COMSYS-MAIN", repository.getStoreLocation());
    }

    @Test
    void translatesInterruptionToCancellation() {
        Thread.currentThread().interrupt();
        try {
            assertThrows(CancellationException.class, () -> repository.findBasePrice(1L));
            assertTrue(Thread.currentThread().isInterrupted(), "Interrupt flag must be preserved");
        } finally {
            Thread.interrupted(); // очищаємо прапорець, щоб не вплинути на інші тести
        }
    }
}
