package serviceTest

import kotlinx.coroutines.async
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import model.Graph
import model.Level
import model.Point
import model.Source
import model.Transition
import model.Vehicle
import model.VehicleType
import service.server.ServerConnectionClient
import service.server.ServerConnectionService
import service.server.WorldProperties
import testsupport.TrafficServerFixture
import utils.Constants
import utils.Colorization.toRGBA
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

class ServerConnectionWebSocketTest {
    private suspend fun waitUntil(condition: () -> Boolean) {
        withTimeout(5_000.milliseconds) {
            while (!condition()) {
                delay(20.milliseconds)
            }
        }
    }

    @Test
    fun httpConnectionCheckLoadsWorldListWithoutCreatingWorld() = runBlocking {
        val server = TrafficServerFixture()
        server.start()
        val client = ServerConnectionClient(httpBaseUrl = server.baseUrl)

        try {
            client.checkHttpConnection()
            val worlds = client.loadWorlds()

            assertEquals(1, worlds.size)
            assertEquals("world-1", worlds.first().worldId)
            assertEquals(2, worlds.first().columns)
            assertNull(server.lastWorldCreationRequest)
        } finally {
            client.close()
            server.stop()
        }
    }

    @Test
    fun prepareExistingWorldUsesSelectedWorldDimensionsAndFields() = runBlocking {
        val server = TrafficServerFixture(
            worldsJson = """
                [
                  {"worldId":"world-2","columns":3,"rows":2,"fieldHeight":100,"fieldWidth":100}
                ]
            """.trimIndent(),
            fieldResponsesByWorldId = mapOf(
                "world-2" to listOf(
                    """
                    [
                      {
                        "fieldId":"field-world-2",
                        "active":false,
                        "coordinate":{"x":0,"y":0},
                        "parentWorldId":"world-2",
                        "fieldQuellen":[],
                        "fieldTransitions":[]
                      }
                    ]
                    """.trimIndent()
                )
            )
        )
        server.start()
        val client = ServerConnectionClient(httpBaseUrl = server.baseUrl)

        try {
            val world = client.loadWorlds().first()
            val fields = client.prepareExistingWorld(world)

            assertEquals("field-world-2", fields.single().fieldId)
            assertEquals(3, client.getConnectedWorldDimensions()?.columns)
            assertEquals(2, client.getConnectedWorldDimensions()?.rows)
            assertEquals("world-2", withTimeout(5_000.milliseconds) { server.requestedFieldWorldIds.receive() })
        } finally {
            client.close()
            server.stop()
        }
    }

    @Test
    fun connectionOpensOnlyAfterAcknowledgmentAndDisconnectContainsRequiredFields() = runBlocking {
        ServerConnectionService.clearConnectionLoss()
        val server = TrafficServerFixture()
        server.start()
        val client = ServerConnectionClient(httpBaseUrl = server.baseUrl)
        try {
            client.prepareWorld()
            val connection = async { client.connectToField("field-0-0") }

            val connectJson = server.receiveJson()
            assertEquals("FIELD_CONNECT", connectJson.getValue("type").jsonPrimitive.content)
            assertEquals("field-0-0", connectJson.getValue("fieldId").jsonPrimitive.content)
            assertFalse(client.checkConnectionStatus())

            server.releaseWebSocketResponse.complete(Unit)
            assertEquals("field-0-0", connection.await())
            assertTrue(client.checkConnectionStatus())

            client.close()
            val disconnectJson = server.receiveJson()
            assertEquals("FIELD_DISCONNECT", disconnectJson.getValue("type").jsonPrimitive.content)
            assertEquals("field-0-0", disconnectJson.getValue("fieldId").jsonPrimitive.content)
            assertNull(ServerConnectionService.connectionLossEvent)
        } finally {
            client.close()
            server.stop()
            ServerConnectionService.clearConnectionLoss()
        }
    }

    @Test
    fun invalidMessageFormatKeepsConnectionClosed() = runBlocking {
        ServerConnectionService.clearConnectionLoss()
        val server = TrafficServerFixture(
            webSocketResponse =
                """{"type":"ERROR","errorCode":"INVALID_MESSAGE_FORMAT","message":"Message could not be parsed"}"""
        )
        server.start()
        val client = ServerConnectionClient(httpBaseUrl = server.baseUrl)
        try {
            client.prepareWorld()
            server.releaseWebSocketResponse.complete(Unit)

            val error = assertFailsWith<IllegalStateException> {
                client.connectToField("field-0-0")
            }
            server.receiveJson()

            assertEquals(
                "INVALID_MESSAGE_FORMAT: Message could not be parsed",
                error.message
            )
            assertFalse(client.checkConnectionStatus())
            assertEquals(null, client.getConnectedFieldId())
            assertNull(ServerConnectionService.connectionLossEvent)
        } finally {
            client.close()
            server.stop()
            ServerConnectionService.clearConnectionLoss()
        }
    }

    @Test
    fun suddenServerStopReportsConnectionLossAndKeepsReconnectTarget() = runBlocking {
        ServerConnectionService.clearConnectionLoss()
        val server = TrafficServerFixture()
        server.start()
        val client = ServerConnectionClient(httpBaseUrl = server.baseUrl)

        try {
            client.prepareWorld()
            val connection = async { client.connectToField("field-0-0") }
            server.receiveJson()
            server.releaseWebSocketResponse.complete(Unit)
            assertEquals("field-0-0", connection.await())
            assertTrue(client.checkConnectionStatus())

            server.stop()

            waitUntil {
                !client.checkConnectionStatus() &&
                    ServerConnectionService.connectionLossEvent != null
            }

            val event = ServerConnectionService.connectionLossEvent
            assertEquals("world-1", event?.previousWorldId)
            assertEquals("field-0-0", event?.previousFieldId)
            assertEquals("world-1", client.getLastConnectedWorldId())
            assertEquals("field-0-0", client.getLastConnectedFieldId())
            assertNull(client.getConnectedFieldId())
        } finally {
            client.close()
            runCatching { server.stop() }
            ServerConnectionService.clearConnectionLoss()
        }
    }

    @Test
    fun switchToFieldDisconnectsCurrentFieldAndConnectsSelectedTarget() = runBlocking {
        ServerConnectionService.clearConnectionLoss()
        val server = TrafficServerFixture(
            worldsJson = """
                [
                  {"worldId":"world-1","columns":2,"rows":2,"fieldHeight":100,"fieldWidth":100},
                  {"worldId":"world-2","columns":2,"rows":2,"fieldHeight":100,"fieldWidth":100}
                ]
            """.trimIndent(),
            fieldResponsesByWorldId = mapOf(
                "world-1" to listOf(TrafficServerFixture.DEFAULT_FIELDS_JSON),
                "world-2" to listOf(
                    """
                    [
                      {
                        "fieldId":"field-2-0",
                        "active":false,
                        "coordinate":{"x":0,"y":0},
                        "parentWorldId":"world-2",
                        "fieldQuellen":[],
                        "fieldTransitions":[]
                      }
                    ]
                    """.trimIndent()
                )
            )
        )
        server.start()
        val client = ServerConnectionClient(httpBaseUrl = server.baseUrl)

        try {
            client.prepareWorld()
            server.releaseWebSocketResponse.complete(Unit)
            assertEquals("field-0-0", client.connectToField("field-0-0"))
            val initialConnect = server.receiveJson()
            assertEquals("FIELD_CONNECT", initialConnect.getValue("type").jsonPrimitive.content)

            val targetWorld = WorldProperties("world-2", 2, 2, 100, 100)
            assertEquals("field-2-0", client.switchToField(targetWorld, "field-2-0"))

            val disconnectJson = server.receiveJson()
            assertEquals("FIELD_DISCONNECT", disconnectJson.getValue("type").jsonPrimitive.content)
            assertEquals("field-0-0", disconnectJson.getValue("fieldId").jsonPrimitive.content)

            val connectJson = server.receiveJson()
            assertEquals("FIELD_CONNECT", connectJson.getValue("type").jsonPrimitive.content)
            assertEquals("field-2-0", connectJson.getValue("fieldId").jsonPrimitive.content)

            assertTrue(client.checkConnectionStatus())
            assertEquals("world-2", client.getCurrentWorldId())
            assertEquals("field-2-0", client.getConnectedFieldId())
        } finally {
            client.close()
            server.stop()
            ServerConnectionService.clearConnectionLoss()
        }
    }

    @Test
    fun switchToOccupiedFieldKeepsExistingConnectionWithoutDisconnect() = runBlocking {
        ServerConnectionService.clearConnectionLoss()
        val server = TrafficServerFixture(
            fieldResponsesByWorldId = mapOf(
                "world-1" to listOf(TrafficServerFixture.DEFAULT_FIELDS_JSON),
                "world-2" to listOf(
                    """
                    [
                      {
                        "fieldId":"field-2-0",
                        "active":true,
                        "coordinate":{"x":0,"y":0},
                        "parentWorldId":"world-2",
                        "fieldQuellen":[],
                        "fieldTransitions":[]
                      }
                    ]
                    """.trimIndent()
                )
            )
        )
        server.start()
        val client = ServerConnectionClient(httpBaseUrl = server.baseUrl)

        try {
            client.prepareWorld()
            server.releaseWebSocketResponse.complete(Unit)
            client.connectToField("field-0-0")
            server.receiveJson()

            val targetWorld = WorldProperties("world-2", 2, 2, 100, 100)
            assertFailsWith<IllegalStateException> {
                client.switchToField(targetWorld, "field-2-0")
            }

            assertTrue(client.checkConnectionStatus())
            assertEquals("world-1", client.getCurrentWorldId())
            assertEquals("field-0-0", client.getConnectedFieldId())
            assertTrue(server.messages.tryReceive().isFailure)
        } finally {
            client.close()
            server.stop()
            ServerConnectionService.clearConnectionLoss()
        }
    }

    @Test
    fun failedSwitchRollsBackToPreviousFieldWhenPossible() = runBlocking {
        ServerConnectionService.clearConnectionLoss()
        val server = TrafficServerFixture(
            webSocketResponses = listOf(
                """{"type":"ACKNOWLEDGMENT","success":true,"message":"Field connected"}""",
                """{"type":"ERROR","errorCode":"FIELD_REGISTRATION_FAILED","message":"Field is already active"}""",
                """{"type":"ACKNOWLEDGMENT","success":true,"message":"Field connected"}"""
            ),
            fieldResponsesByWorldId = mapOf(
                "world-1" to listOf(TrafficServerFixture.DEFAULT_FIELDS_JSON),
                "world-2" to listOf(
                    """
                    [
                      {
                        "fieldId":"field-2-0",
                        "active":false,
                        "coordinate":{"x":0,"y":0},
                        "parentWorldId":"world-2",
                        "fieldQuellen":[],
                        "fieldTransitions":[]
                      }
                    ]
                    """.trimIndent()
                )
            )
        )
        server.start()
        val client = ServerConnectionClient(httpBaseUrl = server.baseUrl)

        try {
            client.prepareWorld()
            server.releaseWebSocketResponse.complete(Unit)
            client.connectToField("field-0-0")
            server.receiveJson()

            val targetWorld = WorldProperties("world-2", 2, 2, 100, 100)
            assertFailsWith<IllegalStateException> {
                client.switchToField(targetWorld, "field-2-0")
            }

            val disconnectJson = server.receiveJson()
            assertEquals("FIELD_DISCONNECT", disconnectJson.getValue("type").jsonPrimitive.content)
            assertEquals("field-0-0", disconnectJson.getValue("fieldId").jsonPrimitive.content)

            val failedConnectJson = server.receiveJson()
            assertEquals("FIELD_CONNECT", failedConnectJson.getValue("type").jsonPrimitive.content)
            assertEquals("field-2-0", failedConnectJson.getValue("fieldId").jsonPrimitive.content)

            val rollbackConnectJson = server.receiveJson()
            assertEquals("FIELD_CONNECT", rollbackConnectJson.getValue("type").jsonPrimitive.content)
            assertEquals("field-0-0", rollbackConnectJson.getValue("fieldId").jsonPrimitive.content)

            assertTrue(client.checkConnectionStatus())
            assertEquals("world-1", client.getCurrentWorldId())
            assertEquals("field-0-0", client.getConnectedFieldId())
        } finally {
            client.close()
            server.stop()
            ServerConnectionService.clearConnectionLoss()
        }
    }

    @Test
    fun transitionAddedLoadsAndPublishesCompleteTransition() = runBlocking {
        ServerConnectionService.clearConnectionLoss()
        val server = TrafficServerFixture(
            webSocketMessagesAfterConnect = listOf(
                """{"type":"TRANSITION_ADDED","fieldId":"field-0-0","transitionNodeId":"transition-1"}"""
            )
        )
        server.start()
        val client = ServerConnectionClient(httpBaseUrl = server.baseUrl)
        val graph = Graph()
        val source = Source(
            x = 10.0,
            y = 25.0,
            elevation = 0,
            direction = 0.0,
            spawnCount = 0,
            graph = graph,
            vehicleSpawnQueue = mutableListOf()
        )
        val level = Level(1, "server transition event", emptyList(), source)
        client.setLevel(level)
        val listenerSawLocalTransition = CompletableDeferred<Boolean>()
        client.setTransitionAddedListener { transition ->
            listenerSawLocalTransition.complete(
                transition.nodeId == "transition-1" &&
                    level.getTransitions().any { it.nodeId == transition.nodeId }
            )
        }

        try {
            client.prepareWorld()
            val connection = async { client.connectToField("field-0-0") }
            server.receiveJson()
            server.releaseWebSocketResponse.complete(Unit)
            connection.await()

            val transitionLookup = server.receiveHttpRequest()
            assertEquals("GET", transitionLookup.method)
            assertEquals(
                "/worlds/world-1/fields/field-0-0/transitions/transition-1",
                transitionLookup.path
            )
            assertTrue(
                withTimeout(5_000.milliseconds) { listenerSawLocalTransition.await() }
            )

            val localTransition = level.getTransitions().single()
            assertEquals(
                "transition-1",
                localTransition.nodeId
            )
            assertEquals(Constants.ROAD_DETECTION_TABLE_WIDTH_CM, localTransition.getX())
            assertEquals(Constants.ROAD_DETECTION_TABLE_HEIGHT_CM * 0.5, localTransition.getY())
            assertTrue(
                client.getWorldFields()
                    .first { it.fieldId == "field-0-0" }
                    .fieldTransitions
                    .any { it.nodeId == "transition-1" }
            )
        } finally {
            client.close()
            server.stop()
            ServerConnectionService.clearConnectionLoss()
        }
    }

    @Test
    fun transitionAddedMirrorsCoordinateWhenConnectedFieldIsTarget() = runBlocking {
        ServerConnectionService.clearConnectionLoss()
        val fieldsJson = """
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
                "active":false,
                "coordinate":{"x":100,"y":0},
                "parentWorldId":"world-1",
                "fieldQuellen":[],
                "fieldTransitions":[]
              }
            ]
        """.trimIndent()
        val server = TrafficServerFixture(
            fieldsJson = fieldsJson,
            webSocketMessagesAfterConnect = listOf(
                """{"type":"TRANSITION_ADDED","fieldId":"field-1-0","transitionNodeId":"transition-1"}"""
            )
        )
        server.start()
        val client = ServerConnectionClient(httpBaseUrl = server.baseUrl)
        val graph = Graph()
        val source = Source(
            x = 10.0,
            y = 25.0,
            elevation = 0,
            direction = 0.0,
            spawnCount = 0,
            graph = graph,
            vehicleSpawnQueue = mutableListOf()
        )
        val level = Level(1, "server transition target event", emptyList(), source)
        client.setLevel(level)
        val receivedTransition = CompletableDeferred<Unit>()
        client.setTransitionAddedListener {
            receivedTransition.complete(Unit)
        }

        try {
            client.prepareWorld()
            val connection = async { client.connectToField("field-1-0") }
            server.receiveJson()
            server.releaseWebSocketResponse.complete(Unit)
            connection.await()

            val transitionLookup = server.receiveHttpRequest()
            assertEquals("GET", transitionLookup.method)
            assertEquals(
                "/worlds/world-1/fields/field-1-0/transitions/transition-1",
                transitionLookup.path
            )
            withTimeout(5_000.milliseconds) { receivedTransition.await() }

            val localTransition = level.getTransitions().single()
            assertEquals(0.0, localTransition.getX())
            assertEquals(Constants.ROAD_DETECTION_TABLE_HEIGHT_CM * 0.5, localTransition.getY())
            assertTrue(localTransition.isReceiving)
        } finally {
            client.close()
            server.stop()
            ServerConnectionService.clearConnectionLoss()
        }
    }

    @Test
    fun vehicleArrivalWebSocketMessageDispatchesToVehicleSourceCallback() = runBlocking {
        ServerConnectionService.clearConnectionLoss()
        val server = TrafficServerFixture(
            webSocketMessagesAfterConnect = listOf(
                """
                {
                  "type":"VEHICLE_ARRIVAL",
                  "transitionNodeId":"transition-42",
                  "fromFieldId":"field-0-0",
                  "toFieldId":"field-1-0",
                  "level":0,
                  "vehicleProperties":{
                    "type":"Car",
                    "color":{"r":255,"g":0,"b":0,"a":255},
                    "currentSpeed":11.5
                  }
                }
                """.trimIndent()
            )
        )
        server.start()
        val client = ServerConnectionClient(httpBaseUrl = server.baseUrl)
        val receivedArrival = CompletableDeferred<String>()
        client.onVehicleSource = { msg ->
            val properties = msg.vehicleProperties?.jsonObject
            receivedArrival.complete(
                listOf(
                    msg.type,
                    msg.transitionNodeId,
                    msg.fromFieldId,
                    msg.toFieldId,
                    properties?.getValue("type")?.jsonPrimitive?.content,
                    properties?.getValue("currentSpeed")?.jsonPrimitive?.double
                ).joinToString("|")
            )
        }

        try {
            client.prepareWorld()
            val connection = async { client.connectToField("field-0-0") }
            server.receiveJson()
            server.releaseWebSocketResponse.complete(Unit)
            connection.await()

            assertEquals(
                "VEHICLE_ARRIVAL|transition-42|field-0-0|field-1-0|Car|11.5",
                withTimeout(5_000.milliseconds) { receivedArrival.await() }
            )
        } finally {
            client.close()
            server.stop()
            ServerConnectionService.clearConnectionLoss()
        }
    }

    @Test
    fun vehicleDepartureSendsTransferredVehicleStateAndTransitionIds() = runBlocking {
        ServerConnectionService.clearConnectionLoss()
        val server = TrafficServerFixture()
        server.start()
        val client = ServerConnectionClient(httpBaseUrl = server.baseUrl)

        try {
            client.prepareWorld()
            val connection = async { client.connectToField("field-0-0") }
            server.receiveJson()
            server.releaseWebSocketResponse.complete(Unit)
            connection.await()

            val graph = Graph()
            val start = Point(0.0, 0.0, 0, graph)
            val vehicleType = VehicleType("Bike", 2.0, "green", 90.0, 20.0, 40.0, 1.0)
            val vehicle = Vehicle(
                type = vehicleType,
                currentPoint = start,
                color = vehicleType.getColor(),
                id = 7,
                roadNetwork = graph.getRoadNetwork(),
                initialSpeed = 12.5
            )
            val transition = Transition(
                x = 100.0,
                y = 50.0,
                elevation = 0,
                graph = graph,
                isSending = true,
                fromField = "field-0-0",
                toField = "field-1-0",
                nodeId = "transition-42"
            )

            client.vehicleDeparture(vehicle, transition)

            val departureJson = server.receiveJson()
            assertEquals("VEHICLE_DEPARTURE", departureJson.getValue("type").jsonPrimitive.content)
            assertEquals("transition-42", departureJson.getValue("transitionNodeId").jsonPrimitive.content)
            assertEquals("field-0-0", departureJson.getValue("fromFieldId").jsonPrimitive.content)
            assertEquals("field-1-0", departureJson.getValue("toFieldId").jsonPrimitive.content)

            val properties = departureJson.getValue("vehicleProperties").jsonObject
            assertEquals("Bike", properties.getValue("type").jsonPrimitive.content)
            assertEquals(12.5, properties.getValue("currentSpeed").jsonPrimitive.double)

            val expectedColor = "green".toRGBA()
            val color = properties.getValue("color").jsonObject
            assertEquals(expectedColor.r, color.getValue("r").jsonPrimitive.int)
            assertEquals(expectedColor.g, color.getValue("g").jsonPrimitive.int)
            assertEquals(expectedColor.b, color.getValue("b").jsonPrimitive.int)
            assertEquals(expectedColor.a, color.getValue("a").jsonPrimitive.int)
        } finally {
            client.close()
            server.stop()
            ServerConnectionService.clearConnectionLoss()
        }
    }

}
