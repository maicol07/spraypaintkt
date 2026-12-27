package it.maicol07.spraypaintkt_processor

import com.google.devtools.ksp.processing.SymbolProcessor
import com.google.devtools.ksp.processing.SymbolProcessorEnvironment
import com.google.devtools.ksp.processing.SymbolProcessorProvider
import com.google.auto.service.AutoService

/** Package of the generated `registerResources()`. Modules used together must not share it. */
private const val REGISTRY_PACKAGE_OPTION = "spraypaintkt.registryPackage"

@AutoService(SymbolProcessorProvider::class)
class ResourceSchemaAnnotationProvider : SymbolProcessorProvider {
    override fun create(environment: SymbolProcessorEnvironment): SymbolProcessor {
        return ResourceSchemaProcessor(
            logger = environment.logger,
            codeGenerator = environment.codeGenerator,
            registryPackage = environment.options[REGISTRY_PACKAGE_OPTION]?.ifBlank { null }
                ?: "it.maicol07.spraypaintkt",
        )
    }
}