<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/banner-dark.svg">
    <source media="(prefers-color-scheme: light)" srcset="docs/assets/banner-light.svg">
    <img alt="Spraypaint.kt" src="docs/assets/banner-light.svg" width="540">
  </picture>
</p>

> Inspired by [Spraypaint.JS](https://github.com/graphiti-api/spraypaint.js)

Kotlin Multiplatform library for interacting with JSON:API-compliant APIs, generated from annotated schemas with KSP.

## Modules

- `core`: resource model, queries, serialization and HTTP abstraction.
- `annotation`: `@ResourceSchema`, `@Attr`, `@Relation` and `@DefaultInstance`.
- `processor`: KSP resource generator.
- `openapi-generator`: writes resource schemas from a JSON:API OpenAPI document (see [docs/openapi-generation.md](docs/openapi-generation.md)).
- `ktor-integration`: Ktor implementation of the HTTP abstraction.

## Installation

### Android/Jvm only
Add the following to your `build.gradle.kts` file:
```kotlin
plugins {
    id("com.google.devtools.ksp") version "2.3.11"
}

dependencies {
    implementation("it.maicol07.spraypaintkt:core:$version")
    implementation("it.maicol07.spraypaintkt:annotation:$version")
    ksp("it.maicol07.spraypaintkt:processor:$version")
}
```

### Multiplatform
Add the following to your `build.gradle.kts` file:
```kotlin
plugins {
    kotlin("multiplatform") version "2.4.10"
    id("com.google.devtools.ksp") version "2.3.11"
}

kotlin {
    sourceSets.commonMain.dependencies {
        implementation("it.maicol07.spraypaintkt:core:$version")
        implementation("it.maicol07.spraypaintkt:annotation:$version")
    }
}

dependencies {
    add("kspCommonMainMetadata", "it.maicol07.spraypaintkt:processor:$version")
}

// Workaround for KSP only in Common Main.
// https://github.com/google/ksp/issues/567
tasks.withType<com.google.devtools.ksp.gradle.KspAATask>().configureEach {
    if (name != "kspCommonMainKotlinMetadata") {
        dependsOn("kspCommonMainKotlinMetadata")
    }
}

kotlin.sourceSets.commonMain {
    kotlin.srcDir("build/generated/ksp/metadata/commonMain/kotlin")
}
```

### Android artifacts
Each library publishes a single Android artifact (`core-android`, `annotation-android`,
`ktor-integration-android`), not one per build type. Depending on the root coordinates
is enough — Gradle module metadata picks the Android variant. Only builds that pin
`*-android-debug` or `*-android-release` need a change; see the
[migration guide](docs/migration-3.0.md#android-artifacts).

### Snapshots
You can find snapshots on [Github Packages](https://github.com/maicol07?tab=packages&repo_name=spraypaintkt).
To use them, you need to add the following to your `settings.gradle.kts` file:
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
Then, you have to add your username and a personal access token to your `local.properties` file:
```properties
ghpr.user=USERNAME
ghpr.key=TOKEN
```
> [!NOTE]
> More info can be found [here](https://docs.github.com/en/packages/working-with-a-github-packages-registry/working-with-the-gradle-registry#using-a-published-package)

## 3.0.0 migration

The 3.0.0 release candidates contain breaking API changes. Follow the [migration guide](docs/migration-3.0.md) before upgrading, including when moving from `3.0.0-rc1` to a later candidate.

## Configuration
Create a configuration object that implements the `JsonApiConfig` interface and mark it with the `@DefaultInstance` annotation
(this way the default instance will be used for every resource when not specified).
This object will contain the base URL of the API, the pagination strategy, and the HTTP client to use.
You can use any HTTP client you want, as long as you wrap it in a `HttpClient` implementation.
The library provides a Ktor integration (see [Ktor Integration](#ktor))

Example:
```kotlin
@DefaultInstance
data object AppJsonApiConfig: JsonApiConfig {
    override val baseUrl: String = "https://safrs.onrender.com/api"
    override val paginationStrategy = PaginationStrategy.OFFSET_BASED
    override val httpClient: HttpClient = KtorHttpClient()
}
```

### Defining resources
You can define your resources by creating an interface or (abstract) class that ends with `Schema` and annotating it with the `@ResourceSchema` annotation.
The annotation requires the `resourceType` and `endpoint` properties to be set, but you can also set the configuration object to use (if not the default one).
```kotlin
@ResourceSchema(resourceType = "Book", endpoint = "Books")
interface BookSchema {}

// Or
@ResourceSchema(resourceType = "Book", endpoint = "Books")
abstract class BookSchema {}
```

#### Adding attributes
You can add attributes to your resource schema by prepending the `@Attr` annotation to an interface (or abstract class) property:
```kotlin
@ResourceSchema(resourceType = "Book", endpoint = "Books")
interface BookSchema {
    @Attr val title: String
}

// Or

@ResourceSchema(resourceType = "Book", endpoint = "Books")
abstract class BookSchema {
    @Attr abstract val title: String
}
```

If you wish to use a different property name than the one returned by the API, you can set the attribute name returned by the API in the `@Attr` annotation:
```kotlin
@ResourceSchema(resourceType = "Book", endpoint = "Books")
interface BookSchema {
    @Attr("my_title") val title: String
}
```

By default, the library will convert property names to snake_case when searching for the attribute in the JSONAPI response.
You can toggle this behavior by setting the `autoTransform` property in the `@ResourceSchema` annotation.
```kotlin
@ResourceSchema(resourceType = "Book", endpoint = "Books")
interface BookSchema {
    @Attr(autoTransform = true) val title: String
}
```

You can set a default value for the attribute by setting a getter for the interface property or an initializer for the abstract class property:
```kotlin
@ResourceSchema(resourceType = "Book", endpoint = "Books")
interface BookSchema {
    @Attr val title: String
        get() = "Default title"
}

// Or

@ResourceSchema(resourceType = "Book", endpoint = "Books")
abstract class BookSchema {
    @Attr val title: String = "Default title"
}
```

> [!IMPORTANT]
> An interface doesn't have a backing field for the property, so it won't be stored in the property but the getter will be called every time you access the property.

#### Adding relationships
You can add relationships to your model by prepending the `@Relation` annotation to an interface (or abstract class) property.
```kotlin
@ResourceSchema(resourceType = "Book", endpoint = "Books")
interface BookSchema {
    @Attr val title: String
    
    @Relation val reviews: List<ReviewSchema>
    @Relation val publisher: PublisherSchema
    @Relation val author: PersonSchema
    @Relation val reader: PersonSchema
}
```
To-One relationships are automatically identified with the correct type, while To-Many relationships are identified when the type is a `List` or `MutableList` (with the model type in generics).
> [!IMPORTANT]
> It makes no difference if you use `List` or `MutableList`, the library will always return a `MutableList` if the annotation `mutable` property is set to `true` (default is `true`).

If you wish to use a different property name than the one returned by the API, you can set the relationship name returned by the API in the annotation:
```kotlin
@ResourceSchema(resourceType = "Book", endpoint = "Books")
@ToManyRelationship("reviews", ReviewSchema::class, propertyName = "my_reviews")
@ToOneRelationship("publisher", PublisherSchema::class)
@ToOneRelationship("author", PersonSchema::class)
@ToOneRelationship("reader", PersonSchema::class)
interface BookSchema {
    @Attr val title: String
    
    @Relation("field_reviews") val reviews: List<ReviewSchema>
    @Relation val publisher: PublisherSchema
    @Relation val author: PersonSchema
    @Relation val reader: PersonSchema
}
```

You can set a default value for the relationship by setting a getter for the interface property or an initializer for the abstract class property:
```kotlin
@ResourceSchema(resourceType = "Book", endpoint = "Books")
interface BookSchema {
    @Attr val title: String
    
    @Relation val reviews: List<ReviewSchema>
    @Relation val publisher: PublisherSchema
    @Relation val author: PersonSchema
    @Relation val reader: PersonSchema?
        get() = null
}

// Or

@ResourceSchema(resourceType = "Book", endpoint = "Books")
abstract class BookSchema {
    @Attr abstract val title: String
    
    @Relation abstract val reviews: List<ReviewSchema>
    @Relation abstract val publisher: PublisherSchema
    @Relation abstract val author: PersonSchema
    @Relation open val reader: PersonSchema? = null
}
```

> [!WARNING]
> Always set the relation property with a default value to `open` if you're using an abstract class, otherwise a Kotlin inheritance error will be thrown.

> [!TIP]
> If you want a relationship to be nullable (it can assume the value `null`), you can set the type nullable by adding a `?` after the type.

#### Registering resources
To be able to resolve the relationships, you need to register the resources. When you use the generated resources class, these are automatically registered.
But when you aren't using them directly, such as when deserializing instances, you need to register them manually by calling the `registerResources` method on the `ResourceRegistry` object.
```kotlin
ResourceRegistry.registerResources()
```

`registerResources` is generated in the `it.maicol07.spraypaintkt` package. If more than one of your modules contains
schemas, give each of them its own package, otherwise the generated functions clash:
```kotlin
ksp {
    arg("spraypaintkt.registryPackage", "com.example.books")
}
```

### Generating resources
From now on, resources are automatically generated during the build process when schemas have been changed and you should use these classes to interact with the API.
These classes implement the resource schema interfaces you defined and they are named like your schema interface without the `Schema` suffix
and they have the same package as the schema interface.

If the API publishes a JSON:API-flavoured OpenAPI document, the schemas themselves can be written for you:

```shell
./gradlew :openapi-generator:generateSchemas \
  -Pinput=https://api.example.com/openapi.yaml \
  -Ppackage=com.example.models \
  -Poutput=app/src/commonMain/kotlin
```

Both the `enum`/`const`-pinned encoding (jsonapi.rb, Elide, Drupal) and API Platform's are detected automatically.
See [docs/openapi-generation.md](docs/openapi-generation.md) for the document shapes it expects and the type mapping it applies.

### Querying
```kotlin
// Find the book with ID = 1
val response = Book.find(1)
val user = response.data

// Fetch all the books
val response = Book.all()
val users = response.data

// Fetch the first book in the response
val response = Book.first()
val user = response.data
```

#### Filtering
You can filter the results using the `where` method:
```kotlin
val response = Book.where("title", "Journey to the Center of the Earth").all()
val user = response.data

// You can also use the `where` method multiple times
val response = Book.where("title", "Journey to the Center of the Earth").where("email", "john@doe.com").all()
val user = response.data
```

#### Sorting
You can sort the results using the `order` method:
```kotlin
val response = Book.order("title", SortDirection.DESC).all()
val user = response.data
```

#### Pagination
You can paginate the results using the `per` and `page` methods:
```kotlin
val response = Book.per(10).page(2).all()
val user = response.data
```

If you're using offset-based pagination, you have to change the pagination strategy when creating the client and use the `offset` and `limit` methods:
```kotlin
val response = Book.offset(10).limit(50).all()
val user = response.data
```

#### Including relationships
You can include the relationships using the `includes` method:
```kotlin
val response = Book.includes("reviews", "author").all()
val user = response.data
```

> [!CAUTION]
> Only if you include the relationships in the request, the library will be able to resolve them in your model.

### Creating
You can create a new resource using its constructor, filling all the attributes and relationships and then calling the `save` method:

> [!TIP]
> Be sure to use the generated resource class, not the schema interface.

```kotlin
val book = Book()
book.title = "Journey to the Center of the Earth"
val result = book.save()
if (result) {
    // The resource has been created
}
```

### Updating
You can update a resource by modifying the attributes and relationships and then calling the `save` method:

```kotlin
val book = Book.find(1).data
book.title = "Harry Potter and the Philosopher's Stone"
val result = client.save(user)
if (result) {
    // The resource has been updated
}
```

### Deleting
To delete a resource, you can use the `destroy` method:

```kotlin
val result = book.destroy()
if (result) {
    // The resource has been deleted
}
```

## Exceptions
The library provides a `JsonApiException` class, which is thrown when the JSONAPI server returns an error.
You can catch it and handle it as you want:

```kotlin
try {
    val book = Book.find(1)
} catch (e: JsonApiException) {
    // Handle the exception
    println(e.errors)
}
```

## Integrations
### Ktor
The library provides a Ktor integration, which allows you to use the `HttpClient` implementation provided by Ktor.

Add the following to the dependencies (or commonDependencies) block of your `build.gradle.kts` file:
```kotlin
implementation("it.maicol07.spraypaintkt:ktor-integration:$latest_version")
```

You can now create a `Client` instance using the `KtorHttpClient`:

```kotlin
@DefaultInstance
data object AppJsonApiConfig: JsonApiConfig {
    override val baseUrl: String = "https://api.example.com"
    override val paginationStrategy: PaginationStrategy = PaginationStrategy.OFFSET_BASED
    override val httpClient: HttpClient = KtorHttpClient()
}
```

#### Ktor Client Configuration
You can configure the Ktor client by passing a `HttpClientConfig` instance to the `KtorHttpClient` constructor:

```kotlin
@DefaultInstance
data object AppJsonApiConfig: JsonApiConfig {
    override val baseUrl: String = "https://api.example.com"
    override val paginationStrategy: PaginationStrategy = PaginationStrategy.OFFSET_BASED
    override val httpClient: HttpClient = KtorHttpClient(httpClientOptions = {
        install(JsonFeature) {
            serializer = KotlinxSerializer()
        }
    })
}
```

#### Custom Ktor Client
You can use a custom full Ktor client by passing it to the `KtorHttpClient` constructor:

```kotlin

@DefaultInstance
data object AppJsonApiConfig: JsonApiConfig {
    override val baseUrl: String = "https://api.example.com"
    override val paginationStrategy: PaginationStrategy = PaginationStrategy.OFFSET_BASED
    override val httpClient: HttpClient = KtorHttpClient(
        httpClient = HttpClient {
            install(JsonFeature) {
                serializer = KotlinxSerializer()
            }
        }
    )
}
```

## Tests

```shell
./gradlew :test:jvmKotest
```

The default suite is deterministic. Tests against the mutable public demo API are opt-in:

```shell
RUN_LIVE_TESTS=true ./gradlew :test:jvmKotest
```

## Sample

```shell
./gradlew :sample:composeApp:run
./gradlew :sample:composeApp:jsBrowserDevelopmentRun
./gradlew :sample:composeApp:wasmJsBrowserDevelopmentRun
./gradlew :sample:androidApp:installDebug
```

`sample/composeApp` holds the shared Compose code. The platform entry points live
in `sample/androidApp` (Android application) and `sample/iosApp` (Xcode project).
