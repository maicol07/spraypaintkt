package it.maicol07.spraypaintkt_processor

import com.google.devtools.ksp.ApiFeatures
import com.google.devtools.ksp.KspExperimental
import com.google.devtools.ksp.getClassDeclarationByName
import com.google.devtools.ksp.getDeclaredFunctions
import com.google.devtools.ksp.getKotlinClassByName
import com.google.devtools.ksp.isAbstract
import com.google.devtools.ksp.isAnnotationPresent
import com.google.devtools.ksp.processing.CodeGenerator
import com.google.devtools.ksp.processing.KSPLogger
import com.google.devtools.ksp.processing.Resolver
import com.google.devtools.ksp.processing.SymbolProcessor
import com.google.devtools.ksp.symbol.ClassKind
import com.google.devtools.ksp.symbol.KSAnnotated
import com.google.devtools.ksp.symbol.KSClassDeclaration
import com.google.devtools.ksp.symbol.KSFile
import com.google.devtools.ksp.symbol.KSPropertyDeclaration
import com.google.devtools.ksp.symbol.KSType
import com.google.devtools.ksp.validate
import com.squareup.kotlinpoet.ANY
import com.squareup.kotlinpoet.AnnotationSpec
import com.squareup.kotlinpoet.ClassName
import com.squareup.kotlinpoet.CodeBlock
import com.squareup.kotlinpoet.DOUBLE
import com.squareup.kotlinpoet.FLOAT
import com.squareup.kotlinpoet.FileSpec
import com.squareup.kotlinpoet.FunSpec
import com.squareup.kotlinpoet.KModifier
import com.squareup.kotlinpoet.LambdaTypeName
import com.squareup.kotlinpoet.MemberName
import com.squareup.kotlinpoet.ParameterSpec
import com.squareup.kotlinpoet.ParameterizedTypeName
import com.squareup.kotlinpoet.ParameterizedTypeName.Companion.parameterizedBy
import com.squareup.kotlinpoet.PropertySpec
import com.squareup.kotlinpoet.STAR
import com.squareup.kotlinpoet.TypeName
import com.squareup.kotlinpoet.TypeSpec
import com.squareup.kotlinpoet.asClassName
import com.squareup.kotlinpoet.asTypeName
import com.squareup.kotlinpoet.ksp.addOriginatingKSFile
import com.squareup.kotlinpoet.ksp.originatingKSFiles
import com.squareup.kotlinpoet.ksp.toClassName
import com.squareup.kotlinpoet.ksp.toKModifier
import com.squareup.kotlinpoet.ksp.toTypeName
import com.squareup.kotlinpoet.ksp.writeTo
import it.maicol07.spraypaintkt.Resource
import it.maicol07.spraypaintkt.ResourceRegistry
import it.maicol07.spraypaintkt.ResourceSerializer
import it.maicol07.spraypaintkt.Scope
import it.maicol07.spraypaintkt.interfaces.JsonApiConfig
import it.maicol07.spraypaintkt.util.pluralize
import it.maicol07.spraypaintkt_annotation.Attr
import it.maicol07.spraypaintkt_annotation.DefaultInstance
import it.maicol07.spraypaintkt_annotation.Relation
import it.maicol07.spraypaintkt_annotation.ResourceSchema
import kotlinx.serialization.Serializable
import net.pearx.kasechange.toSnakeCase
import kotlin.reflect.KClass

private val TRACK_CHANGES = MemberName("it.maicol07.spraypaintkt.extensions", "trackChanges")

/** Processes [ResourceSchema] annotations in order to create 'model' representations of annotated classes. */
class ResourceSchemaProcessor(
    private val logger: KSPLogger,
    private val codeGenerator: CodeGenerator,
    private val registryPackage: String,
) : SymbolProcessor {
    lateinit var resolver: Resolver
    private var scopeClass: KSClassDeclaration? = null
    private val registeredResources = mutableListOf<ClassName>()
    private val registryOriginatingFiles = mutableSetOf<KSFile>()

    override fun process(resolver: Resolver): List<KSAnnotated> {
        this.resolver = resolver
        this.scopeClass = resolver.getClassDeclarationByName(Scope::class.qualifiedName!!)

        val symbols = resolver.getSymbolsWithAnnotation(ResourceSchema::class.qualifiedName!!)
            .filterIsInstance(KSClassDeclaration::class.java)
            .toList()
        if (symbols.isEmpty()) return emptyList()

        val (validSymbols, unableToProcess) = symbols.partition { it.validate(apiFeatures = object : ApiFeatures {}) }
        if (validSymbols.isEmpty()) return unableToProcess

        val defaultConfig = getDefaultConfig(resolver)
        defaultConfig?.containingFile?.let(registryOriginatingFiles::add)

        for (resourceSchema in validSymbols) {
            logger.info("Found annotated class: ${resourceSchema.qualifiedName?.asString()}")

            if (!resourceSchema.simpleName.asString().endsWith("Schema")) {
                logger.error("ResourceSchema class does not end with 'Schema'", resourceSchema)
                continue
            }

            if (!resourceSchema.isAbstract()) {
                logger.error(
                    "ResourceSchema class must be an interface or abstract class",
                    resourceSchema
                )
                continue
            }

            val resourceSimpleName = resourceSchema.simpleName.asString().removeSuffix("Schema")
            val resourceClassName = ClassName.bestGuess(
                resourceSchema.qualifiedName!!.asString().removeSuffix("Schema")
            )
            val resourceClass = generateResourceClass(
                resolver,
                resourceSchema,
                resourceSimpleName,
                resourceClassName,
                defaultConfig
            )

            val resourceFile =
                FileSpec.builder(resourceSchema.packageName.asString(), resourceClass.name!!)
                    .addType(resourceClass)
                    .build()
            logger.info("Writing file ${resourceFile.name}")
            resourceFile.writeTo(
                codeGenerator,
                false,
                listOfNotNull(defaultConfig?.containingFile) + resourceFile.originatingKSFiles()
            )

            registeredResources.add(resourceClassName)
            resourceSchema.containingFile?.let(registryOriginatingFiles::add)
        }

        return unableToProcess
    }

    override fun finish() {
        if (registeredResources.isEmpty()) return

        val registerResourcesFun = FunSpec.builder("registerResources")
            .receiver(ResourceRegistry::class)
        for (resourceClassName in registeredResources) {
            registerResourcesFun.addStatement(
                "registerResource<%T>(%T.Companion)",
                resourceClassName,
                resourceClassName
            )
        }

        val file = FileSpec.builder(registryPackage, "ResourceFactoryInitializer")
            .addFunction(registerResourcesFun.build())
            .build()
        // Aggregating: a schema added or changed in an incremental build must not drop the other registrations.
        file.writeTo(codeGenerator, true, (symbols + listOfNotNull(defaultConfig)).mapNotNull { it.containingFile })

        val unableToProcess = symbols.filterNot { it.validate(apiFeatures = object : ApiFeatures {}) }.toList()
        return unableToProcess
    }

    @OptIn(KspExperimental::class)
    fun generateResourceClass(
        resolver: Resolver,
        resourceSchema: KSClassDeclaration,
        resourceSimpleName: String,
        resourceClassName: ClassName,
        defaultConfig: KSClassDeclaration?
    ): TypeSpec {
        // Workaround for https://github.com/google/ksp/issues/2356
        val resourceSchemaAnnotation = resourceSchema.findAnnotation<ResourceSchema>()!!
        val resourceSchemaInfo = ResourceSchemaInfo(
            resourceType = resourceSchemaAnnotation.getArgumentValueByName<String>("resourceType").orEmpty(),
            endpoint = resourceSchemaAnnotation.getArgumentValueByName<String>("endpoint").orEmpty(),
            config = (resourceSchemaAnnotation.getArgumentValueByName<KSType>("config")?.declaration
                as? KSClassDeclaration),
        )

        val attributes = getAttributesInfo(resourceSchema)
        val relationships = getRelationshipsInfo(resourceSchema)

        logger.info("Generating resource class: $resourceSimpleName")

        return TypeSpec.classBuilder(resourceSimpleName)
            .addOriginatingKSFile(resourceSchema.containingFile!!)
            .addSuperinterface(Resource::class)
            .let {
                when (resourceSchema.classKind) {
                    ClassKind.INTERFACE -> it.addSuperinterface(resourceSchema.toClassName())
                    ClassKind.CLASS -> it.superclass(resourceSchema.toClassName())
                    else -> throw IllegalArgumentException("ResourceSchema must be an interface or an abstract class")
                    // Should never happen, since we already checked this before
                }
            }
            .addType(
                generateResourceCompanionObject(
                    resourceSchema,
                    resourceClassName,
                    resourceSchemaInfo,
                    defaultConfig
                )
            )
            .addProperty(
                PropertySpec.builder(
                    "companion",
                    Resource.CompanionObj::class.asTypeName().parameterizedBy(resourceClassName)
                )
                    .addModifiers(KModifier.OVERRIDE)
                    .initializer("Companion")
                    .build()
            )
            .addProperties(generateBaseResourceProperties())
            .addAnnotation(
                AnnotationSpec.builder(Serializable::class.asClassName())
                    .addMember("%T.Companion.Serializer::class", resourceClassName).build()
            )
            .addProperties(attributes.map { it.spec })
            .addProperties(relationships.map { it.spec })
            .addFunction(generateConstructor(attributes + relationships))
            .build()
    }

    private fun generateResourceCompanionObject(
        resourceSchema: KSClassDeclaration,
        resourceClassName: ClassName,
        resourceSchemaAnnotation: ResourceSchemaInfo,
        defaultConfig: KSClassDeclaration?
    ) = TypeSpec.companionObjectBuilder()
        .addSuperinterface(
            Resource.CompanionObj::class.asTypeName()
                .parameterizedBy(resourceClassName)
        )
        .addType(
            TypeSpec.objectBuilder("Serializer")
                .superclass(
                    ResourceSerializer::class.asTypeName()
                        .parameterizedBy(resourceClassName)
                )
                .build()
        )
        .addProperty(
            PropertySpec.builder("resourceType", String::class)
                .addModifiers(KModifier.OVERRIDE)
                .initializer("%S", resourceSchemaAnnotation.resourceType.ifEmpty {
                    resourceClassName.simpleName.lowercase()
                })
                .build()
        )
        .addProperty(
            PropertySpec.builder("endpoint", String::class)
                .addModifiers(KModifier.OVERRIDE)
                .initializer("%S", resourceSchemaAnnotation.endpoint.ifEmpty {
                    resourceClassName.simpleName.lowercase().pluralize()
                })
                .build()
        )
        .addProperty(
            PropertySpec.builder("config", JsonApiConfig::class)
                .addModifiers(KModifier.OVERRIDE)
                .initializer(
                    "%T",
                    resourceSchemaAnnotation.config
                        ?.takeUnless { it.qualifiedName?.asString() == JsonApiConfig::class.qualifiedName }
                        ?.asType(emptyList())
                        ?.toTypeName()
                        ?: defaultConfig?.asType(emptyList())?.toTypeName()
                        // The reported error fails the build: the placeholder never reaches the compiler.
                        ?: ANY.also {
                            logger.error(
                                "No default JsonApiConfig found. Provide one in @ResourceSchema or mark a " +
                                    "JsonApiConfig object with @DefaultInstance",
                                resourceSchema
                            )
                        },
                )
                .build()
        )
        .addProperty(
            PropertySpec.builder("factory", LambdaTypeName.get(returnType = resourceClassName))
                .addModifiers(KModifier.OVERRIDE)
                .initializer("{ %T() }", resourceClassName)
                .build()
        )
        .addProperty(
            PropertySpec.builder(
                "schema",
                KClass::class.asTypeName().parameterizedBy(resourceSchema.toClassName())
            )
                .addModifiers(KModifier.OVERRIDE)
                .initializer("%T::class", resourceSchema.toClassName())
                .build()
        )
        .addFunctions(generateScopeFunctions(resourceClassName))
        .addInitializerBlock(
            CodeBlock.builder()
                .addStatement(
                    "%T.%M()",
                    ResourceRegistry::class,
                    MemberName(registryPackage, "registerResources")
                )
                .build()
        )
        .build()

    private val baseResourceProperties = mapOf(
        "id" to CodeBlock.of("%L", "null"),
        "isPersisted" to CodeBlock.of("%L", false),
        "attributes" to CodeBlock.of(
            "%L.%M()",
            "mutableMapOf<String, Any?>()",
            TRACK_CHANGES
        ),
        "relationships" to CodeBlock.of(
            "%L.%M()",
            "mutableMapOf<String, Any?>()",
            TRACK_CHANGES
        ),
        "meta" to CodeBlock.of("%L", "mutableMapOf()"),
        "links" to CodeBlock.of("%L", "mutableMapOf()"),
        "type" to CodeBlock.of("%L", "lazy { companion.resourceType }")
    )
    private val baseResourcePropertiesWithDelegate = listOf("type")

    private fun generateBaseResourceProperties(): Iterable<PropertySpec> =
        resolver.getClassDeclarationByName(Resource::class.qualifiedName!!)!!
            .getAllProperties()
            .filter { it.simpleName.asString() in baseResourceProperties.keys }
            .map { property ->
                val propertyName = property.simpleName.asString()
                PropertySpec.builder(propertyName, property.type.toTypeName())
                    .addModifiers(KModifier.OVERRIDE)
                    .mutable(property.isMutable)
                    .let {
                        if (propertyName in baseResourcePropertiesWithDelegate) {
                            it.delegate(baseResourceProperties[propertyName]!!)
                        } else {
                            it.initializer(baseResourceProperties[propertyName]!!)
                        }
                    }
                    .build()
            }
            .asIterable()

    @OptIn(KspExperimental::class)
    private fun getAttributesInfo(resourceSchema: KSClassDeclaration): List<PropertyInfo> =
        resourceSchema.getAllProperties()
            .filter { it.isAnnotationPresent(Attr::class) }
            .map(::attributeInfo)
            .toList()

    private fun attributeInfo(property: KSPropertyDeclaration): PropertyInfo {
        // Workaround for https://github.com/google/ksp/issues/2356
        val annotation = Attr(
            name = property.getAnnotationValue<Attr, String>("name")!!,
            autoTransform = property.getAnnotationValue<Attr, Boolean>("autoTransform")!!,
            mutable = property.getAnnotationValue<Attr, Boolean>("mutable")!!
        )
        val propertyName = property.simpleName.asString()
        val attributeName = annotation.name.ifEmpty {
            if (annotation.autoTransform) propertyName.toSnakeCase() else propertyName
        }

        logger.info("Generating attribute $propertyName of type ${property.type}")

        val classDeclaration =
            resolver.getClassDeclarationByName(property.type.resolve().declaration.qualifiedName!!)
        val isEnum = classDeclaration?.classKind == ClassKind.ENUM_CLASS
        val isMutable = property.isMutable || annotation.mutable
        val typeName = property.type.toTypeName()

        val spec = PropertySpec.builder(propertyName, typeName)
            .addModifiers(KModifier.OVERRIDE)
            .mutable(isMutable)
            .getter(attributeGetter(property, attributeName, typeName, isEnum))
            .apply { if (isMutable) setter(attributeSetter(attributeName, typeName, isEnum)) }
            .build()
        return PropertyInfo(spec, attributeName, true, isEnum)
    }

    private fun attributeGetter(
        property: KSPropertyDeclaration,
        attributeName: String,
        typeName: TypeName,
        isEnum: Boolean,
    ): FunSpec {
        val propertyName = property.simpleName.asString()
        // Casts to a parameterized type are unchecked because of type erasure: suppress only those.
        val isUncheckedCast = typeName is ParameterizedTypeName && typeName.typeArguments.any { it != STAR }
        val storedValue = when {
            isEnum && typeName.isNullable -> CodeBlock.of(
                "(attributes[%S] as String?)?.let { %T.valueOf(it) }",
                attributeName,
                typeName.copy(nullable = false),
            )

            isEnum -> CodeBlock.of("%T.valueOf(attributes[%S] as String)", typeName, attributeName)
            typeName == ANY.copy(nullable = true) -> CodeBlock.of("attributes[%S]", attributeName)
            // The deserializer picks the number type from the value, not from the declared type.
            typeName.copy(nullable = false) == FLOAT -> numberAs(attributeName, typeName.isNullable, "toFloat()")
            // Going through the decimal representation avoids the Float to Double widening error.
            typeName.copy(nullable = false) == DOUBLE ->
                numberAs(attributeName, typeName.isNullable, "toString()", "toDouble()")
            else -> CodeBlock.of("attributes[%S] as %T", attributeName, typeName)
        }
        val fallback = when {
            !property.isAbstract() -> "super.$propertyName"
            typeName.isNullable -> "null"
            else -> "throw NoSuchElementException(\"$propertyName not found\")"
        }
        return FunSpec.getterBuilder()
            .apply { if (isUncheckedCast) addAnnotation(suppressUncheckedCast()) }
            .addCode("return ")
            .beginControlFlow("if (attributes.containsKey(%S))", attributeName)
            .addStatement("%L", storedValue)
            .nextControlFlow("else")
            .addStatement(fallback)
            .endControlFlow()
            .build()
    }

    private fun numberAs(attributeName: String, nullable: Boolean, vararg conversions: String): CodeBlock {
        val (type, call) = if (nullable) "Number?" to "?." else "Number" to "."
        return CodeBlock.of("(attributes[%S] as $type)" + conversions.joinToString("") { call + it }, attributeName)
    }

    private fun attributeSetter(attributeName: String, typeName: TypeName, isEnum: Boolean): FunSpec {
        val value = when {
            isEnum && typeName.isNullable -> "value?.name"
            isEnum -> "value.name"
            else -> "value"
        }
        return FunSpec.setterBuilder()
            .addParameter("value", typeName)
            .addStatement("attributes[%S] = $value", attributeName)
            .build()
    }

    @OptIn(KspExperimental::class)
    private fun getRelationshipsInfo(resourceSchema: KSClassDeclaration): List<PropertyInfo> =
        resourceSchema.getAllProperties()
            .filter { it.isAnnotationPresent(Relation::class) }
            .mapNotNull { relationshipInfo(resourceSchema, it) }
            .toList()

    /** Reports an error and returns `null` when the property is not a valid relationship. */
    private fun relationshipInfo(resourceSchema: KSClassDeclaration, property: KSPropertyDeclaration): PropertyInfo? {
        // Workaround for https://github.com/google/ksp/issues/2356
        val annotation = Relation(
            name = property.getAnnotationValue<Relation, String>("name")!!,
            autoTransform = property.getAnnotationValue<Relation, Boolean>("autoTransform")!!,
            mutable = property.getAnnotationValue<Relation, Boolean>("mutable")!!
        )
        val propertyName = property.simpleName.asString()
        val relationName =
            annotation.name.ifEmpty { if (annotation.autoTransform) propertyName.toSnakeCase() else propertyName }
        logger.info("Generating attribute $propertyName of type ${property.type}")

        val relationType = property.type.resolve()
        val isToMany =
            relationType.declaration.qualifiedName?.asString() in listOf(
                "kotlin.collections.List",
                "kotlin.collections.MutableList"
            ) && relationType.arguments.isNotEmpty()

        if (property.isMutable) {
            logger.error("Relationship is a var property where a val is expected", property)
            return null
        }

        logger.info("Generating relationship $propertyName of type $resourceSchema")

        val target = if (isToMany) relationType.arguments.first().type!!.resolve() else relationType
        val resourceTypeName = relatedResourceName(property, target) ?: return null
        val typeName = if (isToMany) {
            ClassName("kotlin.collections", if (annotation.mutable) "MutableList" else "List")
                .parameterizedBy(resourceTypeName)
        } else {
            resourceTypeName
        }.copy(nullable = relationType.isMarkedNullable)

        val spec = PropertySpec.builder(propertyName, typeName)
            .mutable(annotation.mutable)
            .getter(relationshipGetter(property, relationName, typeName, resourceTypeName, isToMany))
            .apply { if (annotation.mutable) setter(relationshipSetter(relationName, typeName, isToMany)) }
            .addModifiers(KModifier.OVERRIDE)
            .build()
        return PropertyInfo(spec, relationName, false, isToMany = isToMany)
    }

    /** The generated class of the schema a relationship points at, or `null` after reporting an error. */
    @OptIn(KspExperimental::class)
    private fun relatedResourceName(property: KSPropertyDeclaration, target: KSType): ClassName? {
        val schemaName = target.declaration.qualifiedName?.asString()
        if (schemaName == null) {
            logger.error("Relation ResourceSchema not found", property)
            return null
        }
        val isResourceSchema = resolver.getKotlinClassByName(schemaName)!!.annotations.any {
            it.annotationType.resolve().declaration.qualifiedName?.asString() == ResourceSchema::class.qualifiedName
        }
        if (!isResourceSchema) {
            logger.error("Relationship type is not a ResourceSchema", property)
            return null
        }
        return ClassName.bestGuess(schemaName.removeSuffix("Schema"))
    }

    private fun relationshipGetter(
        property: KSPropertyDeclaration,
        relationName: String,
        typeName: TypeName,
        resourceTypeName: ClassName,
        isToMany: Boolean,
    ): FunSpec {
        val propertyName = property.simpleName.asString()
        // Type arguments are erased at runtime, so only the raw type can be checked.
        val checkedType = if (typeName is ParameterizedTypeName) typeName.copy(typeArguments = listOf(STAR)) else typeName
        val nullCheck =
            if (typeName.isNullable) CodeBlock.of("relationships[%S] == null || ", relationName) else CodeBlock.of("")
        val fallback = when {
            isToMany && (!property.isAbstract() || !typeName.isNullable) -> trackedRelationship(
                if (property.isAbstract()) CodeBlock.of("mutableListOf<%T>()", resourceTypeName)
                else CodeBlock.of(
                    "(super.%N as %T)",
                    propertyName,
                    List::class.asClassName().parameterizedBy(resourceTypeName).copy(nullable = typeName.isNullable),
                ),
                relationName,
                typeName.isNullable,
            )

            !property.isAbstract() -> CodeBlock.of("super.%N", propertyName)
            typeName.isNullable -> CodeBlock.of("null")
            else -> CodeBlock.of("throw NoSuchElementException(%S)", "$propertyName not found")
        }
        return FunSpec.getterBuilder()
            .apply { if (isToMany) addAnnotation(suppressUncheckedCast()) }
            .addCode("return ")
            .beginControlFlow(
                "if (relationships.containsKey(%S) && (%Lrelationships[%S] is %T))",
                relationName,
                nullCheck,
                relationName,
                checkedType,
            )
            .addStatement("relationships[%S] as %T", relationName, typeName)
            .nextControlFlow("else")
            .addStatement("%L", fallback)
            .endControlFlow()
            .build()
    }

    private fun relationshipSetter(relationName: String, typeName: TypeName, isToMany: Boolean): FunSpec {
        val value = CodeBlock.of("value")
        return FunSpec.setterBuilder()
            .addParameter("value", typeName)
            .addStatement(
                "relationships[%S] = %L",
                relationName,
                if (isToMany) trackedRelationship(value, relationName, typeName.isNullable) else value,
            )
            .build()
    }

    private fun suppressUncheckedCast(): AnnotationSpec =
        AnnotationSpec.builder(Suppress::class).addMember("%S", "UNCHECKED_CAST").build()

    private fun getDefaultConfig(resolver: Resolver): KSClassDeclaration? =
        resolver.getSymbolsWithAnnotation(DefaultInstance::class.qualifiedName!!)
            .filterIsInstance<KSClassDeclaration>()
            .firstOrNull { declaration ->
                declaration.superTypes.any {
                    it.resolve().declaration.qualifiedName?.asString() == JsonApiConfig::class.qualifiedName
                }
            }

    @OptIn(KspExperimental::class)
    private fun generateScopeFunctions(resourceType: TypeName): List<FunSpec> {
        val scope = scopeClass ?: return emptyList()
        val methods = scope.getDeclaredFunctions()
        logger.info(
            "Generating scope functions for $resourceType: ${methods.joinToString { it.simpleName.asString() }}"
        )
        val parameterizedScopeType = Scope::class.asTypeName().parameterizedBy(resourceType)
        return listOf(
            FunSpec.builder("scope")
                .addParameter(
                    ParameterSpec.builder(
                        "options", LambdaTypeName.get(
                            receiver = parameterizedScopeType,
                            returnType = Unit::class.java.asTypeName()
                        )
                    )
                        .defaultValue("{}")
                        .build()
                )
                .returns(parameterizedScopeType)
                .addStatement("return %T(%T::class, options)", Scope::class, resourceType)
                .build()
        ) + methods
            .filter { it.isAnnotationPresent(Scope.ScopeMethod::class) }
            .map { method ->
                logger.info("Generating method ${method.simpleName.asString()}")
                val params = method.parameters.filter { it.name != null }
                val returnType = method.returnType!!.resolve().let {
                    val typeArgument = it.arguments.firstOrNull()?.type?.toString()
                    if (typeArgument == "R" || typeArgument == "R?") {
                        (it.declaration as KSClassDeclaration)
                            .toClassName()
                            .parameterizedBy(resourceType.copy(nullable = typeArgument == "R?"))
                    } else {
                        it.toTypeName()
                    }
                }

                FunSpec.builder(method.simpleName.asString())
                    .addAnnotations(
                        method.annotations.mapNotNull {
                            val type = it.annotationType.resolve()
                            // Exclude ScopeMethod annotation
                            if (type.declaration.qualifiedName?.asString() == Scope.ScopeMethod::class.qualifiedName) {
                                null
                            } else {
                                AnnotationSpec.builder(it.annotationType.resolve().toClassName()).build()
                            }
                        }.toList()
                    )
                    .addModifiers(method.modifiers.mapNotNull { it.toKModifier() })
                    .addParameters(params.map {
                        ParameterSpec.builder(
                            it.name!!.asString(),
                            it.type.toTypeName()
                        )
                            .addModifiers(mutableListOf<KModifier>().apply {
                                if (it.isVararg) add(KModifier.VARARG)
                            })
                            .build()
                    })
                    .returns(returnType)
                    .addStatement(
                        "return scope().%L(%L)",
                        method.simpleName.asString(),
                        params.joinToString(", ") { (if (it.isVararg) "*" else "") + it.name!!.asString() })
                    .build()
            }
    }

    private fun trackedRelationship(value: CodeBlock, name: String, nullable: Boolean): CodeBlock {
        val tracked = CodeBlock.of(
            "%L.toMutableList().%M { _, list -> relationships[%S] = list }",
            if (nullable) CodeBlock.of("it") else value,
            TRACK_CHANGES,
            name,
        )
        return if (nullable) CodeBlock.of("%L?.let { %L }", value, tracked) else tracked
    }

    private fun generateConstructor(properties: List<PropertyInfo>): FunSpec {
        val builder = FunSpec.constructorBuilder()

        for (property in properties) {
            val paramName = property.spec.name
            val paramType = property.spec.type.copy(nullable = true)

            builder.addParameter(
                ParameterSpec.builder(paramName, paramType)
                    .defaultValue("null")
                    .build()
            )

            val mapName = if (property.isAttribute) "attributes" else "relationships"

            builder.addCode(
                CodeBlock.builder()
                    .beginControlFlow("if (%N != null)", paramName)
                    .addStatement(
                        "%N[%S] = %L",
                        mapName,
                        property.jsonName,
                        when {
                            property.isEnum -> CodeBlock.of("%N.name", paramName)
                            property.isToMany -> trackedRelationship(CodeBlock.of("%N", paramName), property.jsonName, false)
                            else -> CodeBlock.of("%N", paramName)
                        },
                    )
                    .endControlFlow()
                    .build()
            )
        }

        return builder.build()
    }

    private data class PropertyInfo(
        val spec: PropertySpec,
        val jsonName: String,
        val isAttribute: Boolean,
        val isEnum: Boolean = false,
        val isToMany: Boolean = false,
    )

    private data class ResourceSchemaInfo(
        val resourceType: String,
        val endpoint: String,
        val config: KSClassDeclaration?,
    )
}
