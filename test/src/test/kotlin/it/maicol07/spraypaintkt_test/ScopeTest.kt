package it.maicol07.spraypaintkt_test

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeSameInstanceAs
import it.maicol07.spraypaintkt.JsonApiException
import it.maicol07.spraypaintkt.JsonApiSingleResponse
import it.maicol07.spraypaintkt_test.models.Book
import it.maicol07.spraypaintkt_test.models.NetworkResource
import it.maicol07.spraypaintkt_test.models.PagedResource
import it.maicol07.spraypaintkt_test.models.RecordingHttpClient
import it.maicol07.spraypaintkt_test.models.StubResponse
import kotlinx.serialization.json.JsonPrimitive

private const val PAGE_ERROR = "Page-based pagination is not supported with the current pagination strategy"
private const val OFFSET_ERROR = "Offset-based pagination is not supported with the current pagination strategy"

class ScopeTest : FunSpec({
    test("page-based options are rejected by the offset strategy") {
        shouldThrow<RuntimeException> { NetworkResource.page(1) }.message shouldBe PAGE_ERROR
        shouldThrow<RuntimeException> { NetworkResource.per(1) }.message shouldBe PAGE_ERROR
    }

    test("offset-based options are rejected by the page strategy") {
        shouldThrow<RuntimeException> { PagedResource.limit(1) }.message shouldBe OFFSET_ERROR
        shouldThrow<RuntimeException> { PagedResource.offset(1) }.message shouldBe OFFSET_ERROR
    }

    test("query options map to JSON:API parameters") {
        RecordingHttpClient.response = StubResponse(200, """{"data":[]}""")
        NetworkResource.where("name", 1).extraParam("foo", "bar").select("books", "title", "genre")
            .includes("author", "author.books").limit(3).offset(6).all()
        RecordingHttpClient.lastParameters shouldBe mapOf(
            "filter[name]" to "1",
            "foo" to "bar",
            "fields[books]" to "title,genre",
            "include" to "author,author.books",
            "page[limit]" to "3",
            "page[offset]" to "6",
        )

        PagedResource.page(2).per(10).all()
        RecordingHttpClient.lastParameters shouldBe mapOf("page[number]" to "2", "page[size]" to "10")
        PagedResource.firstOrNull()
        RecordingHttpClient.lastParameters shouldBe mapOf("page[size]" to "1")
    }

    test("find returns the record with its meta and raw response") {
        RecordingHttpClient.response = StubResponse(
            200, """{"data":{"type":"network-resource","id":"1","attributes":{"name":"a"}},"meta":{"count":1}}"""
        )
        val result = NetworkResource.find("1")
        result.data.name shouldBe "a"
        result.meta["count"] shouldBe JsonPrimitive(1)
        result.raw.data!!.id shouldBe "1"
        result.error shouldBe null
    }

    test("find throws on missing records and findOrNull reports the error") {
        for (body in listOf("""{"errors":[]}""", "not json")) {
            RecordingHttpClient.response = StubResponse(404, body)
            shouldThrow<JsonApiException> { NetworkResource.find("1") }.body shouldBe body
            val result = NetworkResource.findOrNull("1")
            result.data shouldBe null
            result.error!!.statusCode shouldBe 404
        }
        RecordingHttpClient.response = StubResponse(200, """{"data":null}""")
        shouldThrow<NoSuchElementException> { NetworkResource.find("1") }
        RecordingHttpClient.response = StubResponse(500, "")
        shouldThrow<JsonApiException> { NetworkResource.findOrNull("1") }.statusCode shouldBe 500
        shouldThrow<JsonApiException> { NetworkResource.first() }.statusCode shouldBe 500
        shouldThrow<JsonApiException> { NetworkResource.last() }.statusCode shouldBe 500
    }

    test("included resources are shared and may be cyclic") {
        val book = Book().apply {
            fromJsonApiResponse(
                JsonApiSingleResponse.fromJsonApiString(
                    """
                    {"data":{"type":"Book","id":"1","relationships":{
                        "author":{"data":{"type":"Person","id":"2"}},
                        "reader":{"data":{"type":"Person","id":"2"}},
                        "reviews":{"data":[{"type":"Review","id":"3"}]}
                    }},"included":[
                        {"type":"Person","id":"2","attributes":{"name":"Ada"}},
                        {"type":"Review","id":"3","relationships":{"book":{"data":{"type":"Book","id":"1"}}}},
                        {"type":"Book","id":"1"}
                    ]}
                    """.trimIndent()
                )
            )
        }
        book.author.name shouldBe "Ada"
        book.reader shouldBeSameInstanceAs book.author
        book.reviews.single().book shouldBeSameInstanceAs book
    }

    test("last keeps the precedence of the sort fields") {
        RecordingHttpClient.response = StubResponse(200, """{"data":[]}""")
        val scope = NetworkResource.scope().order("id").order("name")
        scope.lastOrNull()
        RecordingHttpClient.lastParameters["sort"] shouldBe "-id,-name"
        scope.sort.keys.toList() shouldBe listOf("id", "name")
    }
})
