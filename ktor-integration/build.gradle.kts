import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

plugins {
    kotlin("multiplatform")
    alias(libs.plugins.androidKmpLibrary)
    alias(libs.plugins.mavenPublish)
    alias(libs.plugins.dokkatoo.html)
}

kotlin {
    jvmToolchain(21)
    android {
        namespace = "it.maicol07.spraypaintkt_ktor_integration"
        compileSdk = 37
        minSdk = 26
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_21)
        }
    }
    jvm()
    linuxX64()
    mingwX64()

    listOf(
        iosX64(),
        iosArm64(),
        iosSimulatorArm64(),
        macosArm64()
    ).forEach {
        it.binaries.framework {
            baseName = "ktor-integration"
        }
    }

    js {
        browser()
        nodejs()
    }
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        browser()
        nodejs()
        d8()
    }

    sourceSets {
        commonMain.dependencies {
            api(projects.core)
            api(libs.ktor.client.core)
        }
    }
}

mavenPublishing {
    pom {
        name = "Spraypaint.Kt - Ktor Integration"
        description = "Integration with Ktor for Spraypaint.Kt"
        inceptionYear = "2024"
    }
}
