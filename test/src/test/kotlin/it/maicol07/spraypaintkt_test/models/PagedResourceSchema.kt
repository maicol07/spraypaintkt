package it.maicol07.spraypaintkt_test.models

import it.maicol07.spraypaintkt.PaginationStrategy
import it.maicol07.spraypaintkt.interfaces.HttpClient
import it.maicol07.spraypaintkt.interfaces.JsonApiConfig
import it.maicol07.spraypaintkt_annotation.Attr
import it.maicol07.spraypaintkt_annotation.ResourceSchema

data object PagedConfig : JsonApiConfig {
    override val baseUrl = "https://example.invalid"
    override val paginationStrategy = PaginationStrategy.PAGE_BASED
    override val httpClient: HttpClient = RecordingHttpClient
}

@ResourceSchema("paged-resource", "paged-resources", PagedConfig::class)
interface PagedResourceSchema {
    @Attr var name: String
}
