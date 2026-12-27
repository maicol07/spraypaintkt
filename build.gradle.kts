import com.vanniktech.maven.publish.DeploymentValidation
import com.vanniktech.maven.publish.MavenPublishBaseExtension
import org.jetbrains.dokka.gradle.DokkaExtension
import org.jetbrains.kotlin.gradle.targets.js.yarn.YarnPlugin
import org.jetbrains.kotlin.gradle.targets.js.yarn.YarnRootExtension
import org.jetbrains.kotlin.gradle.targets.wasm.yarn.WasmYarnPlugin
import org.jetbrains.kotlin.gradle.targets.wasm.yarn.WasmYarnRootExtension

plugins {
    //trick: for the same plugin versions in all sub-modules
    alias(libs.plugins.androidKmpLibrary) apply false
    kotlin("multiplatform") version libs.versions.kotlin apply false
    kotlin("plugin.serialization") version libs.versions.kotlin apply false
    alias(libs.plugins.mavenPublish) apply false
    alias(libs.plugins.dokka)
    alias(libs.plugins.ksp) apply false

    // Sample
    alias(libs.plugins.compose.compiler).apply(false)
    alias(libs.plugins.compose).apply(false)
    alias(libs.plugins.android.application).apply(false)
}

version = System.getenv("LIB_VERSION") ?: "3.0.0-rc6"

// Patched versions of the npm tooling that Kotlin 2.5.0 and mocha 11 pin to vulnerable releases.
// After changing them run: ./gradlew rootPackageJson wasmRootPackageJson --rerun-tasks, then kotlinUpgradeYarnLock kotlinWasmUpgradeYarnLock.
plugins.withType<YarnPlugin> {
    extensions.configure<YarnRootExtension> {
        resolution("ws", "8.23.4")
        resolution("**/mocha/diff", "8.0.4")
        resolution("**/mocha/glob", "14.0.9")
        resolution("**/mocha/**/minimatch", "11.0.28")
        resolution("**/mocha/serialize-javascript", "7.1.6")
        resolution("**/karma-webpack/minimatch", "11.0.28")
    }
}
plugins.withType<WasmYarnPlugin> {
    extensions.configure<WasmYarnRootExtension> {
        resolution("ws", "8.23.4")
    }
}

// Shared publishing setup: published modules only declare their own POM name, description and inception year.
subprojects {
    plugins.withId("com.vanniktech.maven.publish") {
        group = "it.maicol07.spraypaintkt"
        version = rootProject.version

        extensions.configure<MavenPublishBaseExtension> {
            publishToMavenCentral(validateDeployment = DeploymentValidation.NONE)

            signAllPublications()
            coordinates(group.toString(), name, version.toString())

            pom {
                url = "https://github.com/maicol07/spraypaintkt"
                licenses {
                    license {
                        name = "The Apache License, Version 2.0"
                        url = "https://www.apache.org/licenses/LICENSE-2.0.txt"
                        distribution = "https://www.apache.org/licenses/LICENSE-2.0.txt"
                    }
                }
                developers {
                    developer {
                        id = "maicol07"
                        name = "Maicol Battistini"
                        url = "https://maicol07.it"
                    }
                }
                scm {
                    url = "https://github.com/maicol07/spraypaintkt"
                    connection = "scm:git:git://github.com/maicol07/spraypaintkt.git"
                    developerConnection = "scm:git:ssh://git@github.com/maicol07/spraypaintkt.git"
                }
            }
        }

        extensions.configure<PublishingExtension> {
            repositories {
                maven {
                    name = "githubPackages"
                    url = uri("https://maven.pkg.github.com/maicol07/spraypaintkt")
                    // username and password (a personal Github access token) should be specified as
                    // `githubPackagesUsername` and `githubPackagesPassword` Gradle properties or alternatively
                    // as `ORG_GRADLE_PROJECT_githubPackagesUsername` and `ORG_GRADLE_PROJECT_githubPackagesPassword`
                    // environment variables
                    credentials(PasswordCredentials::class)
                }
            }
        }
    }

    plugins.withId("org.jetbrains.dokka") {
        extensions.configure<DokkaExtension> {
            dokkaSourceSets.configureEach {
                sourceLink {
                    localDirectory = rootProject.projectDir
                    remoteUrl("https://github.com/maicol07/spraypaintkt/tree/main")
                }
            }
        }
    }
}

dependencies {
    dokka(project(":annotation"))
    dokka(project(":core"))
    dokka(project(":ktor-integration"))
    dokka(project(":openapi-generator"))
    dokka(project(":processor"))
}

dokka {
    moduleName.set("SpraypaintKT")
    moduleVersion.set(version as String)
}
