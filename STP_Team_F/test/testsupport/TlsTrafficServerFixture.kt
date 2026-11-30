package testsupport

import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.engine.applicationEngineEnvironment
import io.ktor.server.engine.embeddedServer
import io.ktor.server.engine.sslConnector
import io.ktor.server.netty.Netty
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import io.ktor.websocket.send
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import service.server.serverConnectionJson
import testsupport.TrafficServerFixture.Companion.DEFAULT_FIELDS_JSON

class TlsTrafficServerFixture(
    private val webSocketResponse: String =
        """{"type":"ACKNOWLEDGMENT","success":true,"message":"Field connected"}""",
    private val worldStatus: HttpStatusCode = HttpStatusCode.OK,
    private val fieldsJson: String = DEFAULT_FIELDS_JSON
) {
    val messages = Channel<String>(Channel.UNLIMITED)
    val releaseWebSocketResponse = CompletableDeferred<Unit>()

    private val server = embeddedServer(
        Netty,
        applicationEngineEnvironment {
            sslConnector(
                keyStore = TestCertificates.serverKeyStore(),
                keyAlias = TestCertificates.KEY_ALIAS,
                keyStorePassword = { TestCertificates.PASSWORD.toCharArray() },
                privateKeyPassword = { TestCertificates.PASSWORD.toCharArray() }
            ) {
                host = "127.0.0.1"
                port = 0
            }
            module {
                install(WebSockets)
                routing {
                    post("/worlds") {
                        call.respondText(
                            if (worldStatus == HttpStatusCode.OK) {
                                """{"worldId":"world-1"}"""
                            } else {
                                "Server unavailable"
                            },
                            ContentType.Application.Json,
                            worldStatus
                        )
                    }
                    get("/worlds/world-1/fields") {
                        call.respondText(fieldsJson, ContentType.Application.Json)
                    }
                    webSocket("/ws/fields") {
                        var responseSent = false
                        for (frame in incoming) {
                            if (frame !is Frame.Text) continue
                            messages.send(frame.readText())
                            if (!responseSent) {
                                releaseWebSocketResponse.await()
                                send(Frame.Text(webSocketResponse))
                                responseSent = true
                            }
                        }
                    }
                }
            }
        }
    )

    lateinit var baseUrl: String
        private set

    suspend fun start() {
        server.start(wait = false)
        val port = server.resolvedConnectors().first().port
        baseUrl = "https://127.0.0.1:$port"
    }

    suspend fun receiveJson(): JsonObject =
        serverConnectionJson
            .parseToJsonElement(withTimeout(5_000) { messages.receive() })
            .jsonObject

    fun stop() {
        server.stop(gracePeriodMillis = 0, timeoutMillis = 5_000)
        messages.close()
    }
}
