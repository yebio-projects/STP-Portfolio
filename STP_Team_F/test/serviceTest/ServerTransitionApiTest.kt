package serviceTest

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.async
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import service.server.ServerConnectionClient
import service.server.TransitionPoint
import service.server.serverConnectionJson
import model.Graph
import model.Level
import model.Source
import testsupport.TrafficServerFixture
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ServerTransitionApiTest {
    @Test
    fun createsTransitionWithConvertedFieldCoordinate() = runBlocking {
        val server = TrafficServerFixture()
        server.start()
        val client = ServerConnectionClient(httpBaseUrl = server.baseUrl)
        try {
            client.prepareWorld()

            val created = client.createTransition(
                fromFieldId = "field-0-0",
                toFieldId = "field-1-0",
                coordinate = TransitionPoint(1.0, 0.5),
                level = 0
            )

            val request = server.receiveHttpRequest()
            val body = serverConnectionJson.parseToJsonElement(request.body).jsonObject
            assertEquals("POST", request.method)
            assertEquals("/worlds/world-1/fields/transitions", request.path)
            assertEquals("field-0-0", body.getValue("fromFieldId").jsonPrimitive.content)
            assertEquals("field-1-0", body.getValue("toFieldId").jsonPrimitive.content)
            assertFalse(body.getValue("biDirectionalWay").jsonPrimitive.content.toBoolean())
            assertEquals(100.0, body.getValue("coordinate").jsonObject.getValue("x").jsonPrimitive.content.toDouble())
            assertEquals(50.0, body.getValue("coordinate").jsonObject.getValue("y").jsonPrimitive.content.toDouble())
            assertEquals("transition-1", created.nodeId)
        } finally {
            client.close()
            server.stop()
        }
    }

    @Test
    fun deletesTransitionUsingOwningFieldAndNodeId() = runBlocking {
        val server = TrafficServerFixture()
        server.start()
        val client = ServerConnectionClient(httpBaseUrl = server.baseUrl)
        try {
            client.deleteTransition(
                nodeId = "transition-1",
                fieldId = "field-0-0",
                worldId = "world-1"
            )

            val request = server.receiveHttpRequest()
            assertEquals("DELETE", request.method)
            assertEquals(
                "/worlds/world-1/fields/field-0-0/transitions/transition-1",
                request.path
            )
        } finally {
            client.close()
            server.stop()
        }
    }

    @Test
    fun deleteTransitionCanUseCurrentFieldPathForOutgoingTransition() = runBlocking {
        val server = TrafficServerFixture()
        server.start()
        val client = ServerConnectionClient(httpBaseUrl = server.baseUrl)
        try {
            client.deleteTransition(
                nodeId = "transition-1",
                fieldId = "field-0-0",
                worldId = "world-1"
            )

            val request = server.receiveHttpRequest()
            assertEquals("DELETE", request.method)
            assertEquals(
                "/worlds/world-1/fields/field-0-0/transitions/transition-1",
                request.path
            )
        } finally {
            client.close()
            server.stop()
        }
    }

    @Test
    fun deleteTransitionCanUseCurrentFieldPathForIncomingTransition() = runBlocking {
        val server = TrafficServerFixture()
        server.start()
        val client = ServerConnectionClient(httpBaseUrl = server.baseUrl)
        try {
            client.deleteTransition(
                nodeId = "transition-1",
                fieldId = "field-1-0",
                worldId = "world-1"
            )

            val request = server.receiveHttpRequest()
            assertEquals("DELETE", request.method)
            assertEquals(
                "/worlds/world-1/fields/field-1-0/transitions/transition-1",
                request.path
            )
        } finally {
            client.close()
            server.stop()
        }
    }

    @Test
    fun creationAndDeletionKeepLevelStateInSync() = runBlocking {
        val server = TrafficServerFixture()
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
        val level = Level(1, "server transitions", emptyList(), source)
        client.setLevel(level)

        try {
            client.prepareWorld()
            val connection = async { client.connectToField("field-0-0") }
            server.receiveJson()
            server.releaseWebSocketResponse.complete(Unit)
            connection.await()

            client.createTransition(
                fromFieldId = "field-0-0",
                toFieldId = "field-1-0",
                coordinate = TransitionPoint(1.0, 0.5),
                level = 0
            )
            server.receiveHttpRequest()

            val transition = level.getTransitions().single()
            assertTrue(transition.isSending)
            assertTrue(transition.isReceiving)
            assertEquals(90.0, transition.getX())
            assertEquals(25.0, transition.getY())

            client.deleteTransition("transition-1")
            server.receiveHttpRequest()
            assertTrue(level.getTransitions().isEmpty())
        } finally {
            client.close()
            server.stop()
        }
    }
}
