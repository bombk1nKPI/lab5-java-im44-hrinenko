package ua.kpi.comsys.polyglot.java;

import java.math.BigDecimal;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ThreadLocalRandom;
import org.jspecify.annotations.Nullable;

/**
 * Репозиторій базових цін товарів. Імітує повільне блокуюче джерело даних
 * (БД / мережевий сервіс) затримкою 150-250 мс на кожен запит.
 */
public class JavaProductRepository {

    static final long MIN_DELAY_MS = 150;
    static final long MAX_DELAY_MS = 250;

    private static final String STORE_LOCATION = "KPI-COMSYS-MAIN";

    /** Захардкоджений каталог: id товару -> базова ціна (UAH). */
    private static final Map<Long, BigDecimal> BASE_PRICES = Map.of(
            1L, new BigDecimal("42999.00"),  // ноутбук
            2L, new BigDecimal("1899.50"),   // механічна клавіатура
            3L, new BigDecimal("899.99"),    // миша
            4L, new BigDecimal("12499.00"),  // монітор 27"
            5L, new BigDecimal("2350.00"),   // навушники
            6L, new BigDecimal("649.90")     // USB-C хаб
    );

    /**
     * Повертає базову ціну товару.
     *
     * @param productId ідентифікатор товару
     * @return ціна товару або {@code null}, якщо товар з таким id невідомий
     * @throws CancellationException якщо потік перервано під час очікування I/O
     */
    public @Nullable BigDecimal findBasePrice(long productId) {
        imitateIoDelay();
        return BASE_PRICES.get(productId);
    }

    public String getStoreLocation() {
        return STORE_LOCATION;
    }

    private static void imitateIoDelay() {
        long delay = ThreadLocalRandom.current().nextLong(MIN_DELAY_MS, MAX_DELAY_MS + 1);
        try {
            Thread.sleep(delay);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            var cancellation = new CancellationException("Price lookup interrupted");
            cancellation.initCause(e);
            throw cancellation;
        }
    }
}
