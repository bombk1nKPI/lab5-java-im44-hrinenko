package ua.kpi.comsys.polyglot.kotlin

import java.math.BigDecimal
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import ua.kpi.comsys.polyglot.java.JavaProductRepository

class JavaProductRepositoryExtensionsTest {

    private val repository = JavaProductRepository()

    @Test
    fun `store header wraps store location`() {
        assertEquals("<< STORE: KPI-COMSYS-MAIN >>", repository.storeHeader())
    }

    @Test
    fun `price or default returns known price`() {
        assertEquals(BigDecimal("899.99"), repository.priceOrDefault(3L))
    }

    @Test
    fun `price or default falls back for unknown product`() {
        assertEquals(BigDecimal.TEN, repository.priceOrDefault(404L))
        assertEquals(BigDecimal.ONE, repository.priceOrDefault(404L, BigDecimal.ONE))
    }

    @Test
    fun `describe price handles null with safe call`() {
        assertEquals("#5: 2350.00 UAH", repository.describePrice(5L))
        assertEquals("#404: price unavailable", repository.describePrice(404L))
    }
}
