<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/banner-dark.svg">
    <source media="(prefers-color-scheme: light)" srcset="docs/assets/banner-light.svg">
    <img alt="Spraypaint.kt" src="docs/assets/banner-light.svg" width="520">
  </picture>
</p>

<p align="center">
  <a href="https://central.sonatype.com/search?q=g:it.maicol07.spraypaintkt"><img alt="Maven Central" src="https://img.shields.io/maven-central/v/it.maicol07.spraypaintkt/core?label=Maven%20Central&color=7F52FF"></a>
  <a href="https://kotlinlang.org"><img alt="Kotlin" src="https://img.shields.io/badge/Kotlin-2.5.0-7F52FF?logo=kotlin&logoColor=white"></a>
  <a href="https://maicol07.github.io/spraypaintkt/"><img alt="API Docs" src="https://img.shields.io/badge/API%20Docs-Dokka-E11D8F"></a>
  <a href="LICENSE"><img alt="License" src="https://img.shields.io/badge/License-Apache%202.0-FF6B00"></a>
</p>

<p align="center">
  Type-safe <a href="https://jsonapi.org/">JSON:API</a> client for Kotlin Multiplatform, inspired by <a href="https://github.com/graphiti-api/spraypaint.js">Spraypaint.JS</a>.<br>
  Define annotated resource schemas and let KSP generate the concrete models, queries, and relationship wiring at compile time.
</p>

<p align="center">
  <a href="#quick-start">Quick start</a> ·
  <a href="#installation">Installation</a> ·
  <a href="#defining-schemas">Schemas</a> ·
  <a href="#querying-and-crud">Querying & CRUD</a> ·
  <a href="#ktor-integration">Ktor</a> ·
  <a href="docs/openapi-generation.md">OpenAPI</a> ·
  <a href="docs/migration-3.0.md">3.0 Migration</a>
</p>

---

## Quick start

1. Declare a default `JsonApiConfig`:

```kotlin
@DefaultInstance
data object AppJsonApiConfig : JsonApiConfig {
    override val baseUrl: String = "https://api.example.com"
    override val paginationStrategy = PaginationStrategy.OFFSET_BASED
    override val httpClient: HttpClient = KtorHttpClient()
}
```

2. Define your resource schemas (interfaces or abstract classes ending in `Schema`):

```kotlin
@ResourceSchema(resourceType = "books", endpoint = "books")
interface BookSchema {
    @Attr val title: String
    @Relation val author: PersonSchema
    @Relation val reviews: List<ReviewSchema>
}
```

3. Build the project. KSP generates `Book`, `Person`, and `Review` in the same package:

```kotlin
// Query with filters, sorting, pagination, and included relationships
val books = Book
    .includes("author", "reviews")
    .where("title", "Dune")
    .order("title", SortDirection.ASC)
    .per(20).page(1)
    .all()
    .data

// Create, update, and delete
val book = Book().apply { title = "Dune Messiah" }
book.save()
book.destroy()
```

---

## Modules and targets

| Module | Coordinate | Purpose |
| :--- | :--- | :--- |
| `core` | `it.maicol07.spraypaintkt:core` | Resource model, query builder, JSON:API serialization, and `HttpClient` interface |
| `annotation` | `it.maicol07.spraypaintkt:annotation` | `@ResourceSchema`, `@Attr`, `@Relation`, and `@DefaultInstance` |
| `processor` | `it.maicol07.spraypaintkt:processor` | KSP code generator for concrete resource classes and registry bootstrap |
| `ktor-integration` | `it.maicol07.spraypaintkt:ktor-integration` | Optional Ktor 3 implementation of `HttpClient` |
| `openapi-generator` | Gradle task (`:openapi-generator`) | Generates `*Schema` interfaces from a JSON:API OpenAPI document |

**Supported targets:** JVM (Java 21), Android (minSdk 26), iOS (`iosArm64`, `iosSimulatorArm64`, `iosX64`), macOS (`macosArm64`), JS (Browser, Node.js), WasmJS (Browser, Node.js, D8), WasmWasi (Wasmtime), Linux (`linuxX64`), Windows (`mingwX64`).

---

## Installation

### Kotlin Multiplatform

```kotlin
plugins {
    kotlin("multiplatform") version "2.5.0"
    id("com.google.devtools.ksp") version "2.3.16"
}

kotlin {
    sourceSets.commonMain.dependencies {
        implementation("it.maicol07.spraypaintkt:core:$version")
        implementation("it.maicol07.spraypaintkt:annotation:$version")
        implementation("it.maicol07.spraypaintkt:ktor-integration:$version") // optional
    }

    sourceSets.commonMain {
        kotlin.srcDir("build/generated/ksp/metadata/commonMain/kotlin")
    }
}

dependencies {
    add("kspCommonMainMetadata", "it.maicol07.spraypaintkt:processor:$version")
}

// Workaround for KSP in commonMain (https://github.com/google/ksp/issues/567)
tasks.withType<com.google.devtools.ksp.gradle.KspAATask>().configureEach {
    if (name != "kspCommonMainKotlinMetadata") {
        dependsOn("kspCommonMainKotlinMetadata")
    }
}
```

### JVM / Android only

```kotlin
plugins {
    id("com.google.devtools.ksp") version "2.3.16"
}

dependencies {
    implementation("it.maicol07.spraypaintkt:core:$version")
    implementation("it.maicol07.spraypaintkt:annotation:$version")
    implementation("it.maicol07.spraypaintkt:ktor-integration:$version") // optional
    ksp("it.maicol07.spraypaintkt:processor:$version")
}
```

<details>
<summary><strong>Android artifacts (3.0+)</strong></summary>

Each library publishes a single Android artifact (`core-android`, `annotation-android`, `ktor-integration-android`) instead of separate debug/release variants. Depending on the root coordinates is enough because Gradle module metadata selects the Android variant automatically. Only builds pinning `*-android-debug` or `*-android-release` need updating; see [docs/migration-3.0.md](docs/migration-3.0.md#android-artifacts).

</details>

<details>
<summary><strong>Snapshots (GitHub Packages)</strong></summary>

Snapshots are published to [GitHub Packages](https://github.com/maicol07?tab=packages&repo_name=spraypaintkt). Add the repository in `settings.gradle.kts`:

```kotlin
dependencyResolutionManagement {
    repositories {
        maven {
            url = uri("https://maven.pkg.github.com/maicol07/spraypaintkt")
            credentials {
                username = project.findProperty("ghpr.user") as String? ?: System.getenv("USERNAME")
                password = project.findProperty("ghpr.key") as String? ?: System.getenv("TOKEN")
            }
        }
    }
}
```

Put your credentials in `local.properties` (never commit them):

```properties
ghpr.user=USERNAME
ghpr.key=TOKEN
```

See the [GitHub Packages Gradle guide](https://docs.github.com/en/packages/working-with-a-github-packages-registry/working-with-the-gradle-registry#using-a-published-package) for details.

</details>

> [!NOTE]
> **Upgrading to 3.0.0?** The 3.0.0 release candidates include breaking API changes. Follow [docs/migration-3.0.md](docs/migration-3.0.md) before upgrading.

---

## Configuration

Implement `JsonApiConfig` and annotate it with `@DefaultInstance` so every resource uses it unless overridden via `@ResourceSchema(config = ...)`.

```kotlin
@DefaultInstance
data object AppJsonApiConfig : JsonApiConfig {
    override val baseUrl: String = "https://safrs.onrender.com/api"
    override val paginationStrategy = PaginationStrategy.OFFSET_BASED
    override val httpClient: HttpClient = KtorHttpClient()
}
```

Any HTTP client works as long as it implements Spraypaint.kt's `HttpClient` interface. For Ktor, see [Ktor integration](#ktor-integration).

---

## Defining schemas

A schema is an `interface` or `abstract class` whose name ends in `Schema`, annotated with `@ResourceSchema`. Set explicit `resourceType` and `endpoint` values for stable wire compatibility.

```kotlin
@ResourceSchema(resourceType = "Book", endpoint = "Books")
interface BookSchema {
    @Attr val title: String
}

// Or as an abstract class
@ResourceSchema(resourceType = "Book", endpoint = "Books")
abstract class BookSchema {
    @Attr abstract val title: String
}
```

### Attributes (`@Attr`)

`@Attr` maps a Kotlin property to a JSON:API attribute. By default, camelCase property names are converted to `snake_case` on the wire (`autoTransform = true`).

```kotlin
@ResourceSchema(resourceType = "Book", endpoint = "Books")
interface BookSchema {
    @Attr val publishedAt: String                    // maps to "published_at"
    @Attr("my_title") val title: String              // explicit JSON key
    @Attr(autoTransform = false) val isbnCode: String // keeps "isbnCode"
    @Attr val subtitle: String
        get() = "Untitled"                           // default value
}
```

In an `abstract class`, defaults use a regular initializer (`@Attr val subtitle: String = "Untitled"`).

> [!IMPORTANT]
> Interface properties have no backing field, so default getters run on every access before a value is assigned.

### Relationships (`@Relation`)

`@Relation` maps to-one and to-many relationships automatically from the property type. Any `List<T>` or `MutableList<T>` is treated as to-many; single types are to-one. Add `?` for nullable relationships.

```kotlin
@ResourceSchema(resourceType = "Book", endpoint = "Books")
interface BookSchema {
    @Attr val title: String

    @Relation("field_reviews") val reviews: List<ReviewSchema>
    @Relation val publisher: PublisherSchema
    @Relation val author: PersonSchema
    @Relation val reader: PersonSchema?
        get() = null
}
```

> [!IMPORTANT]
> When `mutable = true` (the default), generated to-many properties expose a `MutableList` regardless of whether the schema declared `List` or `MutableList`.

> [!WARNING]
> In an `abstract class`, mark any `@Relation` property with a default value as `open` so the generated subclass can override it.

### Registering resources

Generated resource classes register themselves when accessed. If you deserialize payloads before touching a generated class directly, call `registerResources()` at startup:

```kotlin
ResourceRegistry.registerResources()
```

`registerResources()` is generated in `it.maicol07.spraypaintkt` by default. In multi-module builds where more than one module declares schemas, give each module a distinct package in `build.gradle.kts` to avoid clashes:

```kotlin
ksp {
    arg("spraypaintkt.registryPackage", "com.example.books")
}
```

### Generating schemas from OpenAPI

If your backend exposes a JSON:API OpenAPI specification, generate the `*Schema` interfaces directly:

```shell
./gradlew :openapi-generator:generateSchemas \
  -Pinput=https://api.example.com/openapi.yaml \
  -Ppackage=com.example.models \
  -Poutput=app/src/commonMain/kotlin
```

Both `enum`/`const`-pinned schemas (jsonapi.rb, Elide, Drupal) and API Platform schemas are detected automatically. See [docs/openapi-generation.md](docs/openapi-generation.md) for supported document shapes and type mapping.

---

## Querying and CRUD

Use the generated classes (without the `Schema` suffix) for all API calls.

### Querying

| Operation | Example |
| :--- | :--- |
| Find by ID | `Book.find("1").data` |
| Fetch collection | `Book.all().data` |
| Fetch first match | `Book.first().data` |
| Filter (chainable) | `Book.where("title", "Dune").where("language", "en").all()` |
| Sort | `Book.order("title", SortDirection.DESC).all()` |
| Page pagination | `Book.per(10).page(2).all()` |
| Offset pagination | `Book.offset(10).limit(50).all()` |
| Include relationships | `Book.includes("reviews", "author").all()` |

`offset` and `limit` require `PaginationStrategy.OFFSET_BASED` in your `JsonApiConfig`.

> [!CAUTION]
> Relationships are only populated on the returned model if you request them with `includes(...)`.

### Creating, updating, and deleting

```kotlin
// Create
val book = Book().apply {
    title = "Journey to the Center of the Earth"
}
val created: Boolean = book.save()

// Update
val existing = Book.find("1").data
existing.title = "Harry Potter and the Philosopher's Stone"
val updated: Boolean = existing.save()

// Delete
val deleted: Boolean = existing.destroy()
```

### Error handling

When the server returns a JSON:API error response, Spraypaint.kt throws `JsonApiException` with the parsed error objects:

```kotlin
try {
    val book = Book.find("1").data
} catch (e: JsonApiException) {
    println(e.errors)
}
```

---

## Ktor integration

Add `it.maicol07.spraypaintkt:ktor-integration:$version` and pass `KtorHttpClient` to your `JsonApiConfig`.

```kotlin
// Default setup (sets Accept and Content-Type to application/vnd.api+json)
val httpClient = KtorHttpClient()

// Custom Ktor configuration
val configuredClient = KtorHttpClient(
    httpClientOptions = {
        defaultRequest {
            accept(KtorHttpClient.VndApiJson)
            contentType(KtorHttpClient.VndApiJson)
            header(HttpHeaders.Authorization, "Bearer $token")
        }
    }
)

// Reuse an existing Ktor HttpClient (caller remains responsible for closing it)
val sharedClient = KtorHttpClient(httpClient = existingKtorClient)
```

---

## Development

### Running tests

```shell
./gradlew :test:jvmKotest
```

The default test suite is deterministic. Integration tests against the public demo API are opt-in:

```shell
RUN_LIVE_TESTS=true ./gradlew :test:jvmKotest
```

### Running the sample app

`sample/composeApp` holds the shared Compose Multiplatform UI; `sample/androidApp` and `sample/iosApp` contain the Android and iOS entry points.

```shell
./gradlew :sample:composeApp:run                         # Desktop (JVM)
./gradlew :sample:composeApp:jsBrowserDevelopmentRun     # Web (JS)
./gradlew :sample:composeApp:wasmJsBrowserDevelopmentRun # Web (Wasm)
./gradlew :sample:androidApp:installDebug                # Android
```

---

## License

Licensed under the [Apache License 2.0](LICENSE).
