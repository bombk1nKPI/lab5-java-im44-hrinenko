# Лабораторна робота №5: інтероп Java 25 і Kotlin

**Виконав:** Гріненко Роман, група ІМ-44  
**Дисципліна:** Технології розробки на платформі Java  
**Тема:** Двосторонній бінарний і синтаксичний інтероп між Java 25 LTS і Kotlin.

## Опис проєкту

Двошаровий мультимовний модуль **«Оптимізатор динамічного каталогу та цінових стратегій»**:

- **Java-шар** (`ua.kpi.comsys.polyglot.java`): незмінні моделі даних на `record` і репозиторій цін товарів.
  Репозиторій імітує повільне I/O (150–250 мс) і повертає `null` для невідомих товарів.
  Null-контракт описано стандартом **JSpecify** (`@NullMarked` на пакеті, `@Nullable` на методі).
- **Kotlin-шар** (`ua.kpi.comsys.polyglot.kotlin`): сервіс `ProductCatalogOptimizer`. Він паралельно отримує ціни
  через `coroutineScope` + `async`/`awaitAll` на диспатчері поверх **віртуальних потоків Java 25**,
  обробляє `null` і надає Java-клієнтам фасад на `CompletableFuture`.
- **Java-клієнт** (`ua.kpi.comsys.java.HybridApp`) викликає Kotlin-код ідіоматично, без `.Companion`
  і з параметрами за замовчуванням.

## Розрахунок варіанта

```
V = N mod 3 = 5 mod 3 = 2
```

**Варіант 2:** Оптимізатор динамічного каталогу та цінових стратегій.

## Технології

| Компонент          | Версія   |
|--------------------|----------|
| Java (toolchain)   | 25 LTS   |
| Kotlin             | 2.5.0    |
| kotlinx-coroutines | 1.11.0 (`core` + `jdk8`) |
| JSpecify           | 1.0.1    |
| JUnit              | 6.1.3    |
| Gradle (wrapper)   | 9.9.3    |

Усі версії винесено в каталог версій [`gradle/libs.versions.toml`](gradle/libs.versions.toml).

## Структура

```
├── build.gradle.kts                    # java + application + kotlin("jvm"), toolchain 25
├── settings.gradle.kts                 # foojay: автозавантаження JDK 25
├── gradle/libs.versions.toml           # Version Catalog
└── src
    ├── main
    │   ├── java/ua/kpi/comsys
    │   │   ├── java/HybridApp.java                       # Java 25 клієнт (mainClass)
    │   │   └── polyglot/java
    │   │       ├── package-info.java                     # @NullMarked
    │   │       ├── ProductBatchQuery.java                # record + компактний конструктор
    │   │       ├── PricingSummary.java                   # record + компактний конструктор
    │   │       └── JavaProductRepository.java            # @Nullable findBasePrice
    │   └── kotlin/ua/kpi/comsys/polyglot/kotlin
    │       ├── JavaProductRepositoryExtensions.kt        # extension-функції → *Kt
    │       └── ProductCatalogOptimizer.kt                # корутини + Loom + ABI-фасад
    └── test
        ├── java/...                                      # тести records, репозиторію та ABI з боку Java
        └── kotlin/...                                    # тести сервісу та extension-функцій
```

## Реалізація вимог

### 1. JSpecify і null-safety

- [`package-info.java`](src/main/java/ua/kpi/comsys/polyglot/java/package-info.java): `@NullMarked`, тобто всі типи пакета
  за замовчуванням non-null. Тому `getStoreLocation()` у Kotlin має тип `String`, а не платформний `String!`.
- [`JavaProductRepository.findBasePrice`](src/main/java/ua/kpi/comsys/polyglot/java/JavaProductRepository.java) повертає
  `@Nullable BigDecimal`, і Kotlin бачить його як `BigDecimal?`.
- У `build.gradle.kts` увімкнено `-Xjspecify-annotations=strict` і `allWarningsAsErrors`: порушення контракту дає
  **помилку компіляції**, а не попередження.
- Kotlin обробляє `null` оператором Елвіса (`?: defaultPrice`) у `ProductCatalogOptimizer.resolvePrice` і
  `priceOrDefault`, а також безпечним викликом `?.let` у `describePrice`.

**Перевірка:** якщо прибрати `?: defaultPrice` у `resolvePrice`, `./gradlew build` падає на етапі `compileKotlin`:

```
e: .../ProductCatalogOptimizer.kt:127:28 Return type mismatch: expected 'BigDecimal', actual 'BigDecimal?'.
```

### 2. Паралельні корутини на віртуальних потоках

```kotlin
private val loomDispatcher: ExecutorCoroutineDispatcher =
    Executors.newVirtualThreadPerTaskExecutor().asCoroutineDispatcher()

suspend fun calculateBatchValue(query: ProductBatchQuery, defaultPrice: BigDecimal): PricingSummary = coroutineScope {
    val prices = query.productIds()
        .map { id -> async(loomDispatcher) { resolvePrice(id, defaultPrice) } }
        .awaitAll()
    val sum = prices.fold(BigDecimal.ZERO, BigDecimal::add)
    PricingSummary(prices.size, sum, listOf(query.categoryFilter()))
}
```

- Кожен товар обробляється в окремій корутині, а кожна корутина виконується на окремому віртуальному потоці.
  Пакет із N товарів обробляється приблизно за час одного запиту (~250 мс), а не за N × 150–250 мс.
- Блокуючий Java-виклик обгорнуто в `runInterruptible`: скасування корутини перериває `Thread.sleep` у репозиторії.
- Тести перевіряють, що 20 запитів виконуються менш ніж за 1500 мс (послідовно щонайменше 3000 мс)
  і що всі виклики репозиторію відбуваються на віртуальних потоках (`Thread.isVirtual()`).

### 3. Java-friendly ABI

| Kotlin-оголошення | Виклик із Java |
|---|---|
| `companion object { @JvmStatic fun create(repo) }` | `ProductCatalogOptimizer.create(repo)` |
| `@JvmOverloads @Throws fun calculateBatchValueAsync(productIds, defaultPrice = TEN, categoryFilter = "ALL")` | `service.calculateBatchValueAsync(ids)`<br>`service.calculateBatchValueAsync(ids, price)`<br>`service.calculateBatchValueAsync(ids, price, "cat")` |
| `@JvmOverloads fun calculateBatchValueAsync(query: ProductBatchQuery, defaultPrice = TEN)` | `service.calculateBatchValueAsync(query)` |
| `companion object { @JvmStatic @JvmOverloads @Throws fun calculateBatchValueAsync(repo, ids, ...) }` | `ProductCatalogOptimizer.calculateBatchValueAsync(repo, ids)` |
| `companion object { const val DEFAULT_CATEGORY }` | `ProductCatalogOptimizer.DEFAULT_CATEGORY` |
| `class ProductCatalogOptimizer : AutoCloseable` | `try (var service = ProductCatalogOptimizer.create(repo)) { ... }` |

`@Throws(IllegalArgumentException::class)` додає виняток до `throws` у байткоді (видно в `javap`).
Валідація вхідних даних виконується синхронно, тому `IllegalArgumentException` кидається одразу при виклику
фасаду, і Java-клієнт обробляє його звичайним `try/catch`.

### 4. Extension-функції та records

[`JavaProductRepositoryExtensions.kt`](src/main/kotlin/ua/kpi/comsys/polyglot/kotlin/JavaProductRepositoryExtensions.kt)
компілюється в клас `JavaProductRepositoryExtensionsKt` зі статичними методами:

```java
String badge = JavaProductRepositoryExtensionsKt.storeHeader(repo);           // << STORE: KPI-COMSYS-MAIN >>
BigDecimal p = JavaProductRepositoryExtensionsKt.findPriceOrDefault(repo, 404L); // @JvmName + @JvmOverloads → 10
```

Records `ProductBatchQuery` і `PricingSummary` переходять через межу мов в обидва боки. Компактні конструктори
валідують вхідні дані (`Objects.requireNonNull`, непорожній список, додатні id) і роблять незмінні копії списків.
`HybridApp` розбирає результат через record pattern:
`if (summary instanceof PricingSummary(int count, BigDecimal total, List<String> categories))`.

### 5. Мультимовна збірка Gradle

- Плагіни `java`, `application`, `kotlin("jvm")`.
- `java.toolchain` і `kotlin.jvmToolchain` дорівнюють 25, `jvmTarget = JVM_25`, `options.release = 25`.
- `application.mainClass = "ua.kpi.comsys.java.HybridApp"`.
- Додаткова задача `verifyBytecodeVersion` (входить до `check` і `build`) читає заголовки всіх `.class` файлів
  і падає, якщо major version не дорівнює 69.

## Запуск

**Вимоги:** JDK 17+ для запуску Gradle. JDK 25 потрібен для компіляції: Gradle знайде встановлений або
завантажить його автоматично (foojay toolchain resolver).

```sh
# Повна збірка: компіляція, тести, перевірка версії байткоду
./gradlew build

# Запуск Java-клієнта HybridApp
./gradlew run
```

На Windows замість `./gradlew` використовуйте `gradlew.bat`.

### Запуск тестів

```sh
# Усі тести (40 тестів: Java + Kotlin)
./gradlew test

# Окремий клас або тест
./gradlew test --tests "ua.kpi.comsys.polyglot.kotlin.ProductCatalogOptimizerTest"
./gradlew test --tests "*ProductCatalogOptimizerTest.processes products in parallel"
```

HTML-звіт: `build/reports/tests/test/index.html`.

| Тестовий клас | Що перевіряє |
|---|---|
| `ProductBatchQueryTest`, `PricingSummaryTest` | валідацію в компактних конструкторах, незмінність, record patterns |
| `JavaProductRepositoryTest` | ціни, `null` для невідомого id, затримку I/O, обробку переривання |
| `ProductCatalogOptimizerTest` | суму, fallback на `defaultPrice`, паралельність, віртуальні потоки, фасади, валідацію |
| `JavaProductRepositoryExtensionsTest` | extension-функції та обробку `null` |
| `JavaInteropAbiTest` (Java) | виклик Kotlin ABI з Java: `*Kt`, `@JvmStatic`, `@JvmOverloads`, `@Throws`, наскрізний запуск `HybridApp` |

### Перевірка версії байткоду (`javap`)

```sh
./gradlew build
javap -v build/classes/kotlin/main/ua/kpi/comsys/polyglot/kotlin/*.class | grep "major version"
```

PowerShell:

```powershell
Get-ChildItem build/classes/kotlin/main/ua/kpi/comsys/polyglot/kotlin/*.class |
    ForEach-Object { javap -v $_.FullName } | Select-String "major version"
```

Очікуваний результат для кожного класу: `major version: 69` (Java 25). Те саме автоматично перевіряє
`./gradlew verifyBytecodeVersion`.

## Приклад виводу `./gradlew run`

```
=== Java 25 - Kotlin Polyglot Interop Application ===
Extension Result: << STORE: KPI-COMSYS-MAIN >>
Processed result; PricingSummary[processedCount=8, totalCatalogValue=61317.39, categories=[ALL]]
  8 lookups x 150-250 ms finished in 292 ms (parallel on virtual threads)
Record query: 2 items, total 55498.00 UAH, categories [laptops-and-monitors]
Explicit arguments: PricingSummary[processedCount=2, totalCatalogValue=999.98, categories=[accessories]]
Validation error (empty batch): Product IDs list must not be empty
Validation error (negative price): Default price must not be negative: -1
Static facade (category ALL): PricingSummary[processedCount=2, totalCatalogValue=2999.90, categories=[ALL]]
Price #2 or default: 1899.50
Price #404 or default: 0
Describe: #404: price unavailable
```

Товари 404 і 405 відсутні в каталозі: репозиторій повертає `null`, і Kotlin-сервіс підставляє ціну
за замовчуванням (`BigDecimal.TEN`).

> **Примітка про IDE.** Java-розширення VS Code (Eclipse JDT) не компілює Kotlin, тому може показувати в
> `HybridApp.java` хибні помилки «cannot be resolved». Gradle і IntelliJ IDEA збирають проєкт без помилок.
