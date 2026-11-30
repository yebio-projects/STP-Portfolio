package serviceTest

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import service.server.FieldConnectMessage
import service.server.FieldCoordinate
import service.server.FieldDisconnectMessage
import service.server.ServerConnectionClient
import service.server.ServerConnectionService
import service.server.ServerField
import service.server.ServerResponseMessage
import service.server.ServerTransition
import service.server.TransitionPoint
import service.server.acceptsFieldConnection
import service.server.gridCoordinateOf
import service.server.serverConnectionJson
import utils.Constants
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ServerConnectionClientTest {
    private fun emptyField(
        fieldId: String,
        x: Int,
        y: Int,
        active: Boolean = false
    ): ServerField {
        return ServerField(
            fieldId = fieldId,
            active = active,
            coordinate = FieldCoordinate(x, y),
            parentWorldId = "world-1",
            fieldQuellen = emptyList<JsonElement>(),
            fieldTransitions = emptyList()
        )
    }

    @Test
    fun selectFieldIdPrefersOriginWhenAvailable() {
        val client = ServerConnectionClient()

        try {
            val fields = listOf(
                emptyField("field-1-1", 1, 1),
                emptyField("field-0-0", 0, 0)
            )

            assertEquals("field-0-0", client.selectFieldId("world-1", fields))
        } finally {
            runBlocking { client.close() }
        }
    }

    @Test
    fun selectFieldIdFallsBackToFirstEmptyField() {
        val client = ServerConnectionClient()

        try {
            val fields = listOf(
                emptyField("field-1-1", 1, 1),
                ServerField(
                    fieldId = "field-0-0",
                    active = true,
                    coordinate = FieldCoordinate(0, 0),
                    parentWorldId = "world-1",
                    fieldQuellen = emptyList(),
                    fieldTransitions = emptyList()
                )
            )

            assertEquals("field-1-1", client.selectFieldId("world-1", fields))
        } finally {
            runBlocking { client.close() }
        }
    }

    @Test
    fun selectFieldIdThrowsWhenNoEmptyFieldExists() {
        val client = ServerConnectionClient()

        try {
            val occupiedField = ServerField(
                fieldId = "field-0-0",
                active = true,
                coordinate = FieldCoordinate(0, 0),
                parentWorldId = "world-1",
                fieldQuellen = emptyList(),
                fieldTransitions = emptyList()
            )

            assertFailsWith<IllegalStateException> {
                client.selectFieldId("world-1", listOf(occupiedField))
            }
        } finally {
            runBlocking { client.close() }
        }
    }

    @Test
    fun selectFieldIdAllowsInactiveFieldWithOldSourcesForStartFlow() {
        val client = ServerConnectionClient()

        try {
            val field = ServerField(
                fieldId = "field-with-old-data",
                active = false,
                coordinate = FieldCoordinate(0, 0),
                parentWorldId = "world-1",
                fieldQuellen = listOf(serverConnectionJson.parseToJsonElement("""{"nodeId":"old"}""")),
                fieldTransitions = listOf(
                    ServerTransition(
                        nodeId = "old-transition",
                        fromFieldId = "field-with-old-data",
                        toFieldId = "field-neighbor",
                        coordinate = TransitionPoint(1.0, 0.5),
                        biDirectionalWay = true,
                        level = 0
                    )
                )
            )

            assertTrue(client.isSelectableField(field))
            assertEquals("field-with-old-data", client.selectFieldId("world-1", listOf(field)))
        } finally {
            runBlocking { client.close() }
        }
    }

    @Test
    fun successfulAcknowledgmentAcceptsSelectedField() {
        val response = ServerResponseMessage(
            type = "ACKNOWLEDGMENT",
            success = true,
            message = "Field connected"
        )

        assertTrue(response.acceptsFieldConnection())
    }

    @Test
    fun unrelatedServerMessageDoesNotCompleteFieldConnection() {
        val response = ServerResponseMessage(type = "VEHICLE_SOURCE")

        assertFalse(response.acceptsFieldConnection())
    }

    @Test
    fun serverErrorRejectsSelectedField() {
        val error = assertFailsWith<IllegalStateException> {
            ServerResponseMessage(
                type = "ERROR",
                errorCode = "FIELD_REGISTRATION_FAILED",
                message = "Field is already active"
            ).acceptsFieldConnection()
        }

        assertEquals(
            "FIELD_REGISTRATION_FAILED: Field is already active",
            error.message
        )
    }

    @Test
    fun absoluteServerPositionsAreConvertedToMatrixCoordinates() {
        val fields = listOf(
            emptyField("field-0-0", 0, 0),
            emptyField("field-0-1", 100, 0),
            emptyField("field-1-0", 0, 100),
            emptyField("field-1-1", 100, 100)
        )

        assertEquals(FieldCoordinate(0, 0), gridCoordinateOf(fields[0], fields))
        assertEquals(FieldCoordinate(1, 0), gridCoordinateOf(fields[1], fields))
        assertEquals(FieldCoordinate(0, 1), gridCoordinateOf(fields[2], fields))
        assertEquals(FieldCoordinate(1, 1), gridCoordinateOf(fields[3], fields))
    }

    @Test
    fun fieldConnectJsonContainsTypeAndFieldId() {
        val encoded = serverConnectionJson.encodeToString(
            FieldConnectMessage(fieldId = "field-1-2")
        )
        val json = serverConnectionJson.parseToJsonElement(encoded).jsonObject

        assertEquals("FIELD_CONNECT", json.getValue("type").jsonPrimitive.content)
        assertEquals("field-1-2", json.getValue("fieldId").jsonPrimitive.content)
    }

    @Test
    fun fieldDisconnectJsonContainsTypeAndFieldId() {
        val encoded = serverConnectionJson.encodeToString(
            FieldDisconnectMessage(fieldId = "field-1-2")
        )
        val json = serverConnectionJson.parseToJsonElement(encoded).jsonObject

        assertEquals("FIELD_DISCONNECT", json.getValue("type").jsonPrimitive.content)
        assertEquals("field-1-2", json.getValue("fieldId").jsonPrimitive.content)
    }

    @Test
    fun invalidMessageFormatRejectsSelectedField() {
        val error = assertFailsWith<IllegalStateException> {
            ServerResponseMessage(
                type = "ERROR",
                errorCode = "INVALID_MESSAGE_FORMAT",
                message = "Message could not be parsed"
            ).acceptsFieldConnection()
        }

        assertEquals(
            "INVALID_MESSAGE_FORMAT: Message could not be parsed",
            error.message
        )
    }

    @Test
    fun transitionPointMustBeNormalizedAndOnAnEdge() {
        assertEquals(TransitionPoint(1.0, 0.4), TransitionPoint(1.0, 0.4))
        assertFailsWith<IllegalArgumentException> { TransitionPoint(1.1, 0.4) }
        assertFailsWith<IllegalArgumentException> { TransitionPoint(0.5, 0.4) }
    }

    @Test
    fun temporaryOfflineSettingsCleanupRemovesUnusedClient() = runBlocking {
        val previousOnlinePlay = Constants.onlinePlay
        val client = ServerConnectionClient()

        try {
            Constants.onlinePlay = false
            ServerConnectionService.client = client

            ServerConnectionService.closeTemporaryOfflineSettingsClient(ownsTemporaryClient = true)

            assertNull(ServerConnectionService.client)
        } finally {
            Constants.onlinePlay = previousOnlinePlay
            if (ServerConnectionService.client === client) {
                ServerConnectionService.client = null
            }
            client.close()
        }
    }
}
