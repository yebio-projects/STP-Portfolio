package testsupport

import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.request.receiveText
import io.ktor.server.request.uri
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.delete
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import io.ktor.websocket.send
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import service.server.serverConnectionJson

class TrafficServerFixture(
    private val webSocketResponse: String =
        """{"type":"ACKNOWLEDGMENT","success":true,"message":"Field connected"}""",
    private val webSocketResponses: List<String> = listOf(webSocketResponse),
    private val worldStatus: HttpStatusCode = HttpStatusCode.OK,
    private val fieldsJson: String = DEFAULT_FIELDS_JSON,
    private val worldsJson: String = DEFAULT_WORLDS_JSON,
    private val fieldResponsesByWorldId: Map<String, List<String>> = mapOf("world-1" to listOf(fieldsJson)),
    private val transitionJson: String = DEFAULT_TRANSITION_JSON,
    private val webSocketMessagesAfterConnect: List<String> = emptyList(),
    private val deleteStatuses: List<HttpStatusCode> = listOf(HttpStatusCode.OK)
) {
    val messages = Channel<String>(Channel.UNLIMITED)
    val webSocketMessages = Channel<String>(Channel.UNLIMITED)
    val requestedFieldWorldIds = Channel<String>(Channel.UNLIMITED)
    val httpRequests = Channel<RecordedHttpRequest>(Channel.UNLIMITED)
    val releaseWebSocketResponse = CompletableDeferred<Unit>()
    var lastWorldCreationRequest: JsonObject? = null
        private set
    private val fieldRequestCounts = mutableMapOf<String, Int>()
    private var webSocketConnectionCount = 0
    private var deleteRequestCount = 0

    private val server = embeddedServer(CIO, host = "127.0.0.1", port = 0) {
        install(WebSockets)
        routing {
            get("/worlds") {
                call.respondText(
                    if (worldStatus == HttpStatusCode.OK) worldsJson else "Server unavailable",
                    ContentType.Application.Json,
                    worldStatus
                )
            }
            post("/worlds") {
                lastWorldCreationRequest = serverConnectionJson.parseToJsonElement(call.receiveText()).jsonObject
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
            get("/worlds/{worldId}/fields") {
                val worldId = call.parameters["worldId"] ?: "world-1"
                requestedFieldWorldIds.send(worldId)
                val responses = fieldResponsesByWorldId[worldId] ?: listOf(fieldsJson)
                val requestCount = fieldRequestCounts.getOrDefault(worldId, 0)
                fieldRequestCounts[worldId] = requestCount + 1
                call.respondText(
                    responses.getOrElse(requestCount) { responses.last() },
                    ContentType.Application.Json
                )
            }
            get("/worlds/{worldId}/fields/{fieldId}/transitions/{nodeId}") {
                httpRequests.send(
                    RecordedHttpRequest("GET", call.request.uri, "")
                )
                call.respondText(transitionJson, ContentType.Application.Json)
            }
            post("/worlds/{worldId}/fields/transitions") {
                httpRequests.send(
                    RecordedHttpRequest("POST", call.request.uri, call.receiveText())
                )
                call.respondText(
                    transitionJson,
                    ContentType.Application.Json,
                    HttpStatusCode.Created
                )
            }
            delete("/worlds/{worldId}/fields/{fieldId}/transitions/{nodeId}") {
                httpRequests.send(
                    RecordedHttpRequest("DELETE", call.request.uri, "")
                )
                val responseStatus = deleteStatuses.getOrElse(deleteRequestCount) { deleteStatuses.last() }
                deleteRequestCount += 1
                call.respondText(
                    if (responseStatus == HttpStatusCode.OK) "\"Transition deleted\"" else "\"Transition delete failed\"",
                    ContentType.Application.Json,
                    responseStatus
                )
            }
            webSocket("/ws/fields") {
                val connectionIndex = webSocketConnectionCount++
                val response = webSocketResponses.getOrElse(connectionIndex) { webSocketResponses.last() }
                var responseSent = false
                for (frame in incoming) {
                    if (frame !is Frame.Text) continue
                    messages.send(frame.readText())
                    if (!responseSent) {
                        releaseWebSocketResponse.await()
                        send(Frame.Text(response))
                        webSocketMessagesAfterConnect.forEach { message ->
                            send(Frame.Text(message))
                        }
                        launch {
                            for (message in webSocketMessages) {
                                send(Frame.Text(message))
                            }
                        }
                        responseSent = true
                    }
                }
            }
        }
    }

    lateinit var baseUrl: String
        private set

    suspend fun start() {
        server.start(wait = false)
        val port = server.resolvedConnectors().first().port
        baseUrl = "http://127.0.0.1:$port"
    }

    suspend fun receiveJson(): JsonObject =
        serverConnectionJson
            .parseToJsonElement(withTimeout(5_000) { messages.receive() })
            .jsonObject

    suspend fun receiveHttpRequest(): RecordedHttpRequest =
        withTimeout(5_000) { httpRequests.receive() }

    fun stop() {
        server.stop(gracePeriodMillis = 0, timeoutMillis = 5_000)
        messages.close()
        webSocketMessages.close()
        requestedFieldWorldIds.close()
        httpRequests.close()
    }

    companion object {
        val DEFAULT_WORLDS_JSON = """
            [
              {
                "worldId":"world-1",
                "columns":2,
                "rows":2,
                "fieldHeight":100,
                "fieldWidth":100
              }
            ]
        """.trimIndent()

        val DEFAULT_FIELDS_JSON = """
            [
              {
                "fieldId":"field-0-0",
                "active":false,
                "coordinate":{"x":0,"y":0},
                "parentWorldId":"world-1",
                "fieldQuellen":[],
                "fieldTransitions":[]
              },
              {
                "fieldId":"field-1-0",
                "active":true,
                "coordinate":{"x":100,"y":0},
                "parentWorldId":"world-1",
                "fieldQuellen":[],
                "fieldTransitions":[]
              },
              {
                "fieldId":"field-0-1",
                "active":false,
                "coordinate":{"x":0,"y":100},
                "parentWorldId":"world-1",
                "fieldQuellen":[],
                "fieldTransitions":[]
              },
              {
                "fieldId":"field-1-1",
                "active":false,
                "coordinate":{"x":100,"y":100},
                "parentWorldId":"world-1",
                "fieldQuellen":[],
                "fieldTransitions":[]
              }
            ]
        """.trimIndent()

        val DEFAULT_TRANSITION_JSON = """
            {
              "nodeId":"transition-1",
              "fromFieldId":"field-0-0",
              "toFieldId":"field-1-0",
              "coordinate":{"x":1.0,"y":0.5},
              "biDirectionalWay":true,
              "level":0
            }
        """.trimIndent()
    }
}

data class RecordedHttpRequest(
    val method: String,
    val path: String,
    val body: String
)
