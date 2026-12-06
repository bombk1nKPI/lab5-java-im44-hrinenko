import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    java
    application
    alias(libs.plugins.kotlin.jvm)
}

group = "ua.kpi.comsys"
version = "1.0.0"

val javaVersion: Int = libs.versions.java.get().toInt()

repositories {
    mavenCentral()
}

dependencies {
    // Анотації Nullability (JSpecify): @NullMarked, @Nullable
    implementation(libs.jspecify)

    // Корутини + міст CompletableFuture <-> suspend (kotlinx.coroutines.future.future)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.jdk8)

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(javaVersion)
    }
}

kotlin {
    jvmToolchain(javaVersion)

    compilerOptions {
        // Байткод Kotlin-класів: Java 25 (class file major version 69)
        jvmTarget = JvmTarget.fromTarget(javaVersion.toString())
        allWarningsAsErrors = true
        freeCompilerArgs.addAll(
            // Порушення контракту JSpecify (@Nullable) - помилка компіляції, а не попередження
            "-Xjspecify-annotations=strict",
        )
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.release = javaVersion
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(listOf("-Xlint:all", "-Werror"))
}

application {
    mainClass = "ua.kpi.comsys.java.HybridApp"
}

tasks.test {
    useJUnitPlatform()
    testLogging {
        events("passed", "skipped", "failed")
        showStandardStreams = false
    }
}

/**
 * Перевіряє, що всі згенеровані .class файли (Java і Kotlin) мають
 * major version 69 (Java 25). Аналог `javap -v ... | grep "major version"`.
 */
val verifyBytecodeVersion = tasks.register("verifyBytecodeVersion") {
    group = "verification"
    description = "Verifies that every compiled main class has major version 69 (Java 25)."

    val classDirs: FileCollection = sourceSets.main.get().output.classesDirs
    val expectedMajor = 44 + javaVersion
    inputs.files(classDirs)
    dependsOn(tasks.classes)

    doLast {
        val classFiles = classDirs.asFileTree.matching { include("**/*.class") }.files
        check(classFiles.isNotEmpty()) { "No compiled classes found" }

        val wrong = classFiles.mapNotNull { file ->
            val bytes = file.readBytes()
            val major = ((bytes[6].toInt() and 0xFF) shl 8) or (bytes[7].toInt() and 0xFF)
            if (major != expectedMajor) "${file.name}: major version $major" else null
        }
        check(wrong.isEmpty()) {
            "Expected major version $expectedMajor, but found:\n" + wrong.joinToString("\n")
        }
        logger.lifecycle("OK: ${classFiles.size} class files have major version $expectedMajor (Java $javaVersion)")
    }
}

tasks.check {
    dependsOn(verifyBytecodeVersion)
}
