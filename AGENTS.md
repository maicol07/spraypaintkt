# Project rules

## Summary

Spraypaint.kt is a Kotlin Multiplatform JSON:API client. KSP generates concrete resources from annotated schemas. `core` owns the model/query protocol, `annotation` exposes schema annotations, `processor` generates models, `openapi-generator` writes schemas from a JSON:API OpenAPI document, `ktor-integration` adapts Ktor, and `sample/composeApp` exercises Android, JVM, iOS, JS and Wasm.

## Stack

- Kotlin 2.5, KSP 2.3.16, kotlinx.serialization.
- Gradle 9.9 with Java 21 toolchains. AGP 9.5.
- Ktor 3 for the optional HTTP adapter.
- swagger-parser 2.1 + KotlinPoet for the JVM-only OpenAPI schema generator.
- Compose Multiplatform / Material 3 for the sample.
- Kotest JVM tests.

## Conventions

- Common code must compile on JVM, Android, Native, JS and Wasm; do not use JVM-only APIs in `commonMain`.
- Schema types end in `Schema`; generated types remove that suffix.
- Use explicit `resourceType` and `endpoint` values for stable wire compatibility.
- Keep JSON:API relationship cardinality from the schema/runtime collection type. Never collapse a one-item to-many linkage.
- Public JSON/API input is untrusted. Validate shapes and throw specific serialization/protocol errors.
- Keep generated code simple. Add one regression test in `test` for every processor or wire-format bug.
- Tests are deterministic by default. Set `RUN_LIVE_TESTS=true` only for explicit integration runs against the demo API.
- Java/Kotlin bytecode targets are 21. Android min SDK is 26 and compile SDK is 37. Only `sample/androidApp` sets `targetSdk`, at 36; libraries deliberately leave it unset (`android.sdk.defaultTargetSdkToCompileSdkIfUnset=false`).
- KSP only applies to the source set it is declared for. A test source set needs an explicit `kspTest(...)`.
- Kotest 6 skips `jvmKotest` unless the module declares `kotest { customGradleTask = true }`. Without it the task is silently skipped and no test runs.
- `registerResources()` is generated in the package set by the KSP option `spraypaintkt.registryPackage`; `test` overrides it, `sample` covers the default.
- Do not log request/response bodies by default.
- Do not commit generated `build` output, credentials or local SDK configuration.

## Verification

```shell
./gradlew :test:jvmKotest :processor:build :openapi-generator:jvmKotest :core:compileKotlinJs :core:compileKotlinWasmJs
./gradlew :sample:composeApp:compileKotlinJvm :sample:composeApp:compileKotlinJs :sample:composeApp:compileKotlinWasmJs
./gradlew :ktor-integration:assemble :sample:androidApp:assembleDebug
```

Inspect `ktor-integration/build/outputs/aar/ktor-integration.aar!/AndroidManifest.xml` after Android manifest changes. Its declared `minSdkVersion` must remain at least 4; the project value is 26, which prevents legacy implicit permission injection when `targetSdkVersion` is absent from a library AAR.

## Known issues / TODO

- The AGP 9 migration is done. Libraries use `com.android.kotlin.multiplatform.library` and configure Android inside `kotlin { android { } }`; no AGP 8 compatibility opt-out remains in `gradle.properties`.
- The Android artifact is now single-variant. `publishLibraryVariants("release", "debug")` is gone and the two `androidDebug`/`androidRelease` publications collapse into one `android` publication. This changes the published coordinates for Android consumers and needs a release note.
- `sample/composeApp` is a KMP library; `sample/androidApp` is the Android application that owns the manifest, the launcher resources and `AppActivity`. `App()` in `commonMain` is public because the app module consumes it across a project boundary.
- Compose Multiplatform 1.11 dropped the `iosX64` and `macosX64` targets, so `sample/composeApp` no longer declares `iosX64()`. The libraries still publish `iosX64`.
- Kotlin 2.5 makes `macosX64()` a compile error, so the libraries no longer publish `macosX64`. This is a breaking change for Intel Mac consumers and needs a release note. `wasmWasi` runs on `wasmtime()` instead of the deprecated `nodejs()`.
- Compose 1.13 requires compileSdk 37.1, so `sample/androidApp` sets `minorApiLevel = 1`.
- The `compose.*` dependency accessors of the Compose Gradle plugin are deprecated; the sample declares Compose through the version catalog. `material-icons-core` is pinned at 1.7.3, its last published version.
- JSON:API response wrappers use serializable wire DTOs in 3.0.0-rc1. Dynamic attributes and metadata use `Map<String, JsonElement>` and map to Kotlin values at the resource boundary.
- Duplicate `resourceType` registrations intentionally resolve to the first registered schema for compatibility. A future major version should reject ambiguity or require an explicit discriminator.
- `JsonElement.extractedContent` narrows numbers by value, not by declared format, so an attribute is `Int` or `Long` depending on the payload. Generated getters convert only `Float` and `Double`. `openapi-generator` therefore ignores `format` and emits `Int`/`Float`; a typed numeric contract needs a core fix first.
- There is no standard OpenAPI description of JSON:API, so `openapi-generator` detects one of two dialects: `type` pinned via `enum`/`const` (jsonapi.rb, Elide, Drupal), or `type` free-form with the resource type in the component name (API Platform). Flat REST documents carry no relationship information and are rejected rather than half-generated.
- Under the API Platform dialect, relationship targets fall back to the envelope's `included` list and then to a name match. Both are heuristics; a resource with several relationships needs a manual check.
- Live tests mutate a third-party demo service and are not CI-safe. Replace them with a repository-owned local JSON:API test server before enabling them in CI.
- iOS framework embedding cannot be executed on Windows; verify it in Xcode/macOS CI.
- Snapshot publishing targets GitHub Packages only; Maven Central publishing is release-only.
- An injected Ktor `HttpClient` is caller-owned and is not closed by `KtorHttpClient.close()`.
- Docs use Dokka 2 (`:dokkaGenerate`). The publish plugin detects it and puts the Dokka HTML in the `javadoc` jar of every publication.
