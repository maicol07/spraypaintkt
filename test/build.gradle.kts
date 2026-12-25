plugins {
    kotlin("jvm")
    alias(libs.plugins.ksp)
    kotlin("plugin.serialization")
    alias(libs.plugins.kotest)
}

dependencies {
    testImplementation(projects.core)
    testImplementation(projects.ktorIntegration)
    testImplementation(projects.annotation)
    testImplementation(libs.ktor.client.core)
    testImplementation(libs.ktor.client.cio)
    testImplementation(libs.logback.classic)
    testImplementation(libs.ktor.client.logging)
    testImplementation(libs.kotest.assertions.core)
    testImplementation(libs.kotest.framework.engine)
    ksp(projects.processor)
    kspTest(projects.processor)
    testImplementation(libs.kotlinx.serialization.json)
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(21))
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}

kotlin {
    // Generated code must not emit warnings in consumer projects.
    compilerOptions.allWarningsAsErrors = true
}

// The sample covers the default package.
ksp {
    arg("spraypaintkt.registryPackage", "it.maicol07.spraypaintkt_test")
}

kotest {
    customGradleTask = true
}
