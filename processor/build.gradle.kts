plugins {
    kotlin("jvm")
    alias(libs.plugins.ksp)
    alias(libs.plugins.mavenPublish)
    alias(libs.plugins.dokkatoo.html)
}

dependencies {
    api(projects.annotation)
    api(projects.core)
    // KSP
    implementation(libs.symbol.processing.api)
    implementation(libs.kotlinpoet.ksp)

    ksp(libs.auto.service.ksp)
    // NOTE: It's important that you _don't_ use compileOnly here, as it will fail to resolve at compile-time otherwise
    implementation(libs.auto.service.annotations)
    implementation(libs.kasechange)
}

mavenPublishing {
    pom {
        name = "Spraypaint.Kt - KSP Processor"
        description = "KSP resource generator for Spraypaint.Kt"
        inceptionYear = "2024"
    }
}
