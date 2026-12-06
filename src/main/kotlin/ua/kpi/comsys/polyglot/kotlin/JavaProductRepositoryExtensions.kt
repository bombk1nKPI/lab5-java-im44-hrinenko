package ua.kpi.comsys.polyglot.kotlin

import java.math.BigDecimal
import ua.kpi.comsys.polyglot.java.JavaProductRepository

/*
 * Extension-функції для Java-класу JavaProductRepository.
 *
 * Kotlin компілює top-level функції цього файлу у статичні методи класу
 * JavaProductRepositoryExtensionsKt, де receiver стає першим параметром:
 *
 *     String badge = JavaProductRepositoryExtensionsKt.storeHeader(repo);
 */

/** Заголовок магазину. Java: `JavaProductRepositoryExtensionsKt.storeHeader(repo)`. */
fun JavaProductRepository.storeHeader(): String = "<< STORE: $storeLocation >>"

/**
 * Ціна товару з fallback на [defaultPrice], якщо репозиторій повернув `null`.
 *
 * `@JvmName` задає Java-ім'я методу, `@JvmOverloads` генерує перевантаження без
 * параметра за замовчуванням:
 *
 *     JavaProductRepositoryExtensionsKt.findPriceOrDefault(repo, 404L);                  // 10
 *     JavaProductRepositoryExtensionsKt.findPriceOrDefault(repo, 404L, BigDecimal.ONE);  // 1
 */
@JvmName("findPriceOrDefault")
@JvmOverloads
fun JavaProductRepository.priceOrDefault(
    productId: Long,
    defaultPrice: BigDecimal = BigDecimal.TEN,
): BigDecimal = findBasePrice(productId) ?: defaultPrice

/** Текстовий опис ціни: безпечний виклик `?.let` для значення, яке може бути `null`. */
fun JavaProductRepository.describePrice(productId: Long): String =
    findBasePrice(productId)
        ?.let { price -> "#$productId: ${price.toPlainString()} UAH" }
        ?: "#$productId: price unavailable"
