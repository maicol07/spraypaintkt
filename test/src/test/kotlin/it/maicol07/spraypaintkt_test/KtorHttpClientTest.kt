package it.maicol07.spraypaintkt_test

import com.sun.net.httpserver.HttpServer
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.ktor.client.engine.cio.CIO
import it.maicol07.spraypaintkt.interfaces.HttpClientResponse
import it.maicol07.spraypaintkt_ktor_integration.KtorHttpClient
import java.net.InetAddress
import java.net.InetSocketAddress

private data class RecordedRequest(
    val method: String,
    val uri: String,
    val accept: String,
    val contentType: String?,
    val body: String,
)

class KtorHttpClientTest : FunSpec({
    test("requests carry method, query, media type and body, and responses are returned as is") {
        val requests = mutableListOf<RecordedRequest>()
        val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        server.createContext("/") { exchange ->
            requests += RecordedRequest(
                exchange.requestMethod,
                exchange.requestURI.toString(),
                exchange.requestHeaders["Accept"].orEmpty().joinToString(),
                exchange.requestHeaders.getFirst("Content-Type"),
                exchange.requestBody.readBytes().decodeToString(),
            )
            val payload = "answer".encodeToByteArray()
            exchange.sendResponseHeaders(422, payload.size.toLong())
            exchange.responseBody.use { it.write(payload) }
        }
        server.start()
        val client = KtorHttpClient(engineFactory = CIO)
        try {
            val url = "http://${server.address.address.hostAddress}:${server.address.port}/books"
            val query = mapOf("q" to "a")
            val calls = listOf<Triple<String, String, suspend () -> HttpClientResponse>>(
                Triple("GET", "") { client.get(url, query) },
                Triple("PATCH", "patched") { client.patch(url, "patched", query) },
                Triple("POST", "posted") { client.post(url, "posted", query) },
                Triple("PUT", "put") { client.put(url, "put", query) },
                Triple("DELETE", "") { client.delete(url, query) },
            )
            for ((method, body, call) in calls) {
                val response = call()
                response.statusCode shouldBe 422
                response.body shouldBe "answer"
                val request = requests.last()
                request.method shouldBe method
                request.uri shouldBe "/books?q=a"
                request.accept shouldContain "application/vnd.api+json"
                request.body shouldBe body
                if (body.isNotEmpty()) request.contentType!! shouldContain "application/vnd.api+json"
            }
            requests.size shouldBe calls.size
        } finally {
            client.close()
            server.stop(0)
        }
    }
})
