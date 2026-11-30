package service.server

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.client.request.get
import io.ktor.client.request.delete
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.consumeEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.encodeToString
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import model.Level
import model.Graph
import model.Edge
import model.Point
import model.Sink
import model.Source
import model.Transition
import utils.Constants
import utils.Constants.BASE_URL
import javax.net.ssl.X509TrustManager
import model.Vehicle
import utils.Colorization.toRGBA
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds

object ServerConnectionService {
    @Volatile
    var client: ServerConnectionClient? = null

    @Volatile
    var connectionLossEvent: ConnectionLossEvent? = null

    @Volatile
    var connectionLossDialogOpen: Boolean = false

    fun reportConnectionLost(previousWorldId: String?, previousFieldId: String?) {
        if (connectionLossEvent == null) {
            connectionLossEvent = ConnectionLossEvent(
                previousWorldId = previousWorldId,
                previousFieldId = previousFieldId
            )
        }
    }

    fun clearConnectionLoss() {
        connectionLossEvent = null
        connectionLossDialogOpen = false
    }

    fun activeOnlineClient(): ServerConnectionClient? {
        val currentClient = client ?: return null
        return currentClient.takeIf {
            Constants.onlinePlay &&
                it.checkConnectionStatus() &&
                !it.getConnectedFieldId().isNullOrBlank()
        }
    }

    suspend fun closeTemporaryOfflineSettingsClient(ownsTemporaryClient: Boolean) {
        if (!ownsTemporaryClient || Constants.onlinePlay) return
        val currentClient = client ?: return
        if (currentClient.getConnectedFieldId() != null || currentClient.checkConnectionStatus()) return
        client = null
        runCatching { currentClient.close() }
    }
}

data class ConnectionLossEvent(
    val previousWorldId: String?,
    val previousFieldId: String?
)

@Serializable
data class FieldCoordinate(
    val x: Int,
    val y: Int
)

data class WorldDimensions(
    val columns: Int,
    val rows: Int
)

private data class WorldFieldSize(
    val width: Int,
    val height: Int
)

private data class TransitionOwnershipKey(
    val worldId: String,
    val fieldId: String,
    val nodeId: String
)

private enum class TransitionEdgeSide {
    LEFT,
    RIGHT,
    TOP,
    BOTTOM
}

@Serializable
data class WorldCreationRequest(
    val columns: Int,
    val rows: Int,
    val fieldHeight: Int,
    val fieldWidth: Int,
    val deleteToken: String
)

@Serializable
data class WorldCreationResponse(
    val worldId: String
)

@Serializable
data class WorldProperties(
    val worldId: String,
    val columns: Int,
    val rows: Int,
    val fieldHeight: Int,
    val fieldWidth: Int
)

@Serializable
data class TransitionCreationCoordinate(
    val x: Int,
    val y: Int
)

@Serializable
data class TransitionPoint(
    val x: Double,
    val y: Double
) {
    init {
        require(x in 0.0..1.0) { "Transition x must be between 0.0 and 1.0." }
        require(y in 0.0..1.0) { "Transition y must be between 0.0 and 1.0." }
        require(x == 0.0 || x == 1.0 || y == 0.0 || y == 1.0) {
            "A transition must lie on a field edge."
        }
    }
}

@Serializable
data class TransitionCreationRequest(
    val fromFieldId: String,
    val toFieldId: String,
    val coordinate: TransitionCreationCoordinate,
    val biDirectionalWay: Boolean = false,
    val level: Int
)

@Serializable
data class ServerTransition(
    val nodeId: String,
    val fromFieldId: String,
    val toFieldId: String,
    val coordinate: TransitionPoint,
    val biDirectionalWay: Boolean = false,
    val level: Int
)

@Serializable
data class ServerField(
    val fieldId: String,
    val active: Boolean,
    val coordinate: FieldCoordinate,
    val parentWorldId: String,
    val fieldQuellen: List<JsonElement> = emptyList(),
    val fieldTransitions: List<ServerTransition> = emptyList()
)

@Serializable
internal data class FieldConnectMessage(
    val type: String = "FIELD_CONNECT",
    val fieldId: String
)

@Serializable
internal data class FieldDisconnectMessage(
    val type: String = "FIELD_DISCONNECT",
    val fieldId: String
)

@Serializable
internal data class ServerResponseMessage(
    val type: String,
    val success: Boolean? = null,
    val message: String? = null,
    val errorCode: String? = null
)

class ServerConnectionException(
    errorCode: String?,
    serverMessage: String?
) : IllegalStateException(
    listOfNotNull(errorCode, serverMessage).joinToString(": ")
        .ifBlank { "Server rejected field connection." }
)

class ServerConnectionAcknowledgmentTimeoutException(
    cause: Throwable? = null
) : IllegalStateException(
    "Server did not acknowledge field connection in time.",
    cause
)

internal val serverConnectionJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

internal fun ServerResponseMessage.acceptsFieldConnection(): Boolean {
    return when (type) {
        "ACKNOWLEDGMENT" -> {
            if (success == false) {
                throw IllegalStateException(message ?: "Server rejected field connection.")
            }
            true
        }

        "ERROR" -> throw ServerConnectionException(errorCode, message)

        else -> false
    }
}

internal fun gridCoordinateOf(
    field: ServerField,
    fields: List<ServerField>
): FieldCoordinate {
    val columnPositions = fields.map { it.coordinate.x }.distinct().sorted()
    val rowPositions = fields.map { it.coordinate.y }.distinct().sorted()
    val column = columnPositions.indexOf(field.coordinate.x)
    val row = rowPositions.indexOf(field.coordinate.y)
    check(column >= 0 && row >= 0) { "Field ${field.fieldId} has an invalid world coordinate." }
    return FieldCoordinate(column, row)
}

internal fun ServerTransition.toDomainTransition(
    currentFieldId: String,
    fields: List<ServerField>,
    graph: Graph
): Transition {
    require(currentFieldId == fromFieldId || currentFieldId == toFieldId) {
        "Transition $nodeId does not belong to field $currentFieldId."
    }

    val localCoordinate = if (currentFieldId == fromFieldId) {
        coordinate
    } else {
        val fromField = fields.first { it.fieldId == fromFieldId }
        val toField = fields.first { it.fieldId == toFieldId }
        val fromGrid = gridCoordinateOf(fromField, fields)
        val toGrid = gridCoordinateOf(toField, fields)
        when {
            fromGrid.x != toGrid.x -> TransitionPoint(1.0 - coordinate.x, coordinate.y)
            fromGrid.y != toGrid.y -> TransitionPoint(coordinate.x, 1.0 - coordinate.y)
            else -> error("Transition $nodeId connects fields at the same coordinate.")
        }
    }

    return Transition(
        x = localCoordinate.x * Constants.ROAD_DETECTION_TABLE_WIDTH_CM,
        y = (1.0 - localCoordinate.y) * Constants.ROAD_DETECTION_TABLE_HEIGHT_CM,
        elevation = level,
        graph = graph,
        isSending = currentFieldId == fromFieldId,
        fromField = fromFieldId,
        toField = toFieldId,
        nodeId = nodeId,
        biDirectionalWay = biDirectionalWay
    )
}

@Serializable
data class WebSocketMessage(
    val type: String,
    val fieldId: String? = null,
    val transitionNodeId: String? = null,
    val fromFieldId: String? = null,
    val toFieldId: String? = null,
    val level: Int? = null,
    val vehicleProperties: JsonElement? = null,
    val sourceNodeId: String? = null,
    val message: String? = null,
    val success: Boolean? = null,
    val errorCode: String? = null,
    val biDirectionalWay: Boolean? = null
)
class ServerConnectionClient(
    private val httpBaseUrl: String = BASE_URL,
    private val defaultColumns: Int = 2,
    private val defaultRows: Int = 2,
    private val defaultFieldHeight: Int = 100,
    private val defaultFieldWidth: Int = 100,
    private val defaultDeleteToken: String = "team-f-token",
    private val defaultPreferredCoordinate: FieldCoordinate = FieldCoordinate(0, 0),
    private val trustManagerProvider: (() -> X509TrustManager?)? = { ServerTrustStore.trustManager() },
    private var level: Level? = null
) {
    private val json = serverConnectionJson

    private val client = HttpClient(CIO) {
        val configuredTrustManager = trustManagerProvider?.invoke()
        if (configuredTrustManager != null) {
            engine {
                https {
                    trustManager = configuredTrustManager
                }
            }
        }

        install(ContentNegotiation) {
            json(this@ServerConnectionClient.json)
        }
        install(WebSockets) {
            pingInterval = 5_000
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val connectionMutex = Mutex()

    private var websocketSession: DefaultClientWebSocketSession? = null
    private var incomingJob: Job? = null
    private var currentWorldId: String? = null
    private var currentFieldId: String? = null
    private var currentWorldDimensions: WorldDimensions? = null
    private var currentWorldFieldSize: WorldFieldSize? = null
    private var currentWorldFields: List<ServerField> = emptyList()
    private var lastConnectedWorldId: String? = null
    private var lastConnectedFieldId: String? = null
    private var lastConnectedWorldDimensions: WorldDimensions? = null
    private var connectingFieldId: String? = null
    private var connectionOpen = false
    private var closeRequested = false
    private var closed = false
    private var transitionAddedListener: (suspend (ServerTransition) -> Unit)? = null
    private val locallyCreatedTransitions = mutableSetOf<TransitionOwnershipKey>()

    var onVehicleSource: ((WebSocketMessage) -> Unit)? = null

    fun setLevel(level: Level) {
        this.level = level
    }

    suspend fun checkHttpConnection() {
        loadWorlds()
    }

    suspend fun loadWorlds(): List<WorldProperties> {
        val response = client.get("$httpBaseUrl/worlds")
        if (!response.status.isSuccess()) {
            throw IllegalStateException("Server rejected world lookup with ${response.status}")
        }

        return response.body()
    }

    fun setTransitionAddedListener(listener: (suspend (ServerTransition) -> Unit)?) {
        transitionAddedListener = listener
    }

    /**
     * Runs POST /worlds, which creates a new world of a given size
     *
     * Input:
     * * [columns], [rows]: Int - decides the size of the matrix of fields that make up a world
     * * [fieldHeight], [fieldWidth]: Int - decides the size of a single field (= table)
     * * [deleteToken]: String - needs to be provided for the creation to allow later deletion of the world
     *
     * Output:
     * * worldID: String - the server assigns the newly created world an ID that can be used to identify it
     */
    suspend fun createWorld(
        columns: Int = defaultColumns,
        rows: Int = defaultRows,
        fieldHeight: Int = defaultFieldHeight,
        fieldWidth: Int = defaultFieldWidth,
        deleteToken: String = defaultDeleteToken
    ): String {
        validateWorldParameters(columns, rows, fieldHeight, fieldWidth, deleteToken)

        val response = client.post("$httpBaseUrl/worlds") {
            contentType(ContentType.Application.Json)
            setBody(
                WorldCreationRequest(
                    columns = columns,
                    rows = rows,
                    fieldHeight = fieldHeight,
                    fieldWidth = fieldWidth,
                    deleteToken = deleteToken
                )
            )
        }

        if (!response.status.isSuccess()) {
            throw IllegalStateException("Server rejected world creation with ${response.status}")
        }

        return response.body<WorldCreationResponse>().worldId
    }

    /**
     * Runs GET /worlds/{worldId}/fields, which returns a list of all fields in a given world
     *
     * Input: [worldId]: String - identifier created by the server upon creating a world
     *
     * Output: List of all fields, which include the following parameters
     * * fieldId: String - identifier automatically assigned by the server
     * * active: Bool - activity status of the field
     * * coordinate: Object - x and y value of the field in the world (startpoint 0,0 at the bottom left)
     *     * x: Int
     *     * y: Int
     * * parentWorldId: String - worldId of the world the field is a part of
     * * fieldQuellen: List - list of all sources registered to that field
     *     * Object
     *         * fieldId: String
     *         * nodeId: String
     *         * coordinate: Object
     *         * spawnInterval: Double >= 0.1
     * * fieldTransitions: List - list of all transitions registered to that field
     *     * Object
     *         * nodeId: String
     *         * fromFieldId: String
     *         * toFieldId: String
     *         * coordinate: Object
     *         * biDirectionalWay: Bool
     *         * level: Int
     */
    suspend fun loadWorldFields(worldId: String): List<ServerField> {
        require(worldId.isNotBlank()) { "worldId must not be blank" }

        val response = client.get("$httpBaseUrl/worlds/$worldId/fields")
        if (!response.status.isSuccess()) {
            throw IllegalStateException("Server rejected field lookup for $worldId with ${response.status}")
        }

        return parseServerFields(response.bodyAsText())
    }

    suspend fun loadTransition(
        worldId: String,
        fieldId: String,
        nodeId: String
    ): ServerTransition {
        require(worldId.isNotBlank()) { "worldId must not be blank" }
        require(fieldId.isNotBlank()) { "fieldId must not be blank" }
        require(nodeId.isNotBlank()) { "nodeId must not be blank" }

        val response = client.get(
            "$httpBaseUrl/worlds/$worldId/fields/$fieldId/transitions/$nodeId"
        )
        if (!response.status.isSuccess()) {
            throw IllegalStateException(
                "Server rejected transition lookup for $nodeId with ${response.status}"
            )
        }
        return parseServerTransition(response.bodyAsText())
            ?: error("Server returned an invalid transition payload for $nodeId.")
    }

    suspend fun createTransition(
        fromFieldId: String,
        toFieldId: String,
        coordinate: TransitionPoint,
        level: Int,
        worldId: String = currentWorldId
            ?: throw IllegalStateException("No world is currently prepared."),
        biDirectionalWay: Boolean = false
    ): ServerTransition {
        require(fromFieldId.isNotBlank()) { "fromFieldId must not be blank" }
        require(toFieldId.isNotBlank()) { "toFieldId must not be blank" }
        require(fromFieldId != toFieldId) { "A transition must connect two different fields." }
        require(level in 0..2) { "Transition level must be between 0 and 2." }
        val fieldSize = currentWorldFieldSize
            ?: throw IllegalStateException("No world field size is currently prepared.")
        val requestCoordinate = coordinate.toServerRequestCoordinate(fieldSize)

        val response = client.post("$httpBaseUrl/worlds/$worldId/fields/transitions") {
            contentType(ContentType.Application.Json)
            setBody(
                TransitionCreationRequest(
                    fromFieldId = fromFieldId,
                    toFieldId = toFieldId,
                    coordinate = requestCoordinate,
                    biDirectionalWay = biDirectionalWay,
                    level = level
                )
            )
        }
        if (!response.status.isSuccess()) {
            val responseBody = runCatching { response.bodyAsText() }
                .getOrElse { "<failed to read response body: ${it.message}>" }
            debugLog {
                "Server rejected transition creation with ${response.status}. Response body: $responseBody"
            }
            throw IllegalStateException(
                "Server rejected transition creation with ${response.status}: $responseBody"
            )
        }

        return parseServerTransition(response.bodyAsText())
            ?.also { transition ->
                markTransitionLocallyCreated(
                    worldId = worldId,
                    fieldId = currentFieldId ?: fromFieldId,
                    nodeId = transition.nodeId
                )
                applyServerTransition(transition)
            }
            ?: error("Server returned an invalid transition payload after creation.")
    }

    suspend fun deleteTransition(
        nodeId: String,
        fieldId: String = currentFieldId
            ?: throw IllegalStateException("No field is currently connected."),
        worldId: String = currentWorldId
            ?: throw IllegalStateException("No world is currently prepared.")
    ) {
        require(nodeId.isNotBlank()) { "nodeId must not be blank" }

        val response = client.delete(
            "$httpBaseUrl/worlds/$worldId/fields/$fieldId/transitions/$nodeId"
        )
        if (!response.status.isSuccess()) {
            throw IllegalStateException(
                "Server rejected transition deletion for $nodeId with ${response.status}"
            )
        }
        removeServerTransitionLocally(nodeId)
    }

    internal fun removeServerTransitionLocally(nodeId: String) {
        level?.removeTransitionByNodeId(nodeId)
        currentWorldFields = currentWorldFields.map { field ->
            field.copy(fieldTransitions = field.fieldTransitions.filterNot { it.nodeId == nodeId })
        }
        forgetTransitionOwnershipByNodeId(nodeId)
    }

    internal fun retainLocalTransitionsForServerState(
        activeFieldId: String,
        activeTransitionIds: Set<String>
    ) {
        val activeLevel = level ?: return
        val removedNodeIds = activeLevel.getTransitions()
            .filterNot { transition ->
                (transition.fromField == activeFieldId || transition.toField == activeFieldId) &&
                    transition.nodeId in activeTransitionIds
            }
            .map { it.nodeId }
            .distinct()

        activeLevel.removeTransitionsNotBelongingToField(activeFieldId)
        activeLevel.retainTransitionsByNodeIds(activeTransitionIds)
        removedNodeIds.forEach(::forgetTransitionOwnershipByNodeId)
    }

    internal fun isLocallyCreatedTransition(
        nodeId: String,
        fieldId: String? = currentFieldId,
        worldId: String? = currentWorldId
    ): Boolean {
        if (fieldId == null || worldId == null) return false
        return TransitionOwnershipKey(worldId, fieldId, nodeId) in locallyCreatedTransitions
    }

    private fun markTransitionLocallyCreated(
        worldId: String,
        fieldId: String,
        nodeId: String
    ) {
        locallyCreatedTransitions += TransitionOwnershipKey(worldId, fieldId, nodeId)
    }

    private fun forgetTransitionOwnershipByNodeId(nodeId: String) {
        locallyCreatedTransitions.removeAll { it.nodeId == nodeId }
    }

    private fun clearTransitionOwnership() {
        locallyCreatedTransitions.clear()
    }

    internal fun logDebug(message: () -> String) {
        debugLog(message)
    }

    /**
     * Selects a fitting field to project our table onto, using the following criteria
     * * the field is inactive (active == false)
     * * the fields source and transition lists are empty
     * From these fields [preferredCoordinate] is chosen, if possible. Otherwise, the first available is chosen instead
     *
     * Input:
     * * [worldId]: String - identifier created by the server upon creating a world
     * * [fields]: List - list of all fields that are to be considered, usually gained from world creation directly
     * * [preferredCoordinate]: [FieldCoordinate] - position that is chosen if valid and available
     *
     * Output: fieldId: String - returns the chosen ID, which adheres to all the defined criteria
     */
    fun selectFieldId(
        worldId: String,
        fields: List<ServerField>,
        preferredCoordinate: FieldCoordinate = defaultPreferredCoordinate
    ): String {
        val availableFields = fields.filter(::isSelectableField)

        val selectedField = availableFields.firstOrNull { field ->
            gridCoordinateOf(field, fields) == preferredCoordinate
        } ?: availableFields.firstOrNull()
        ?: throw IllegalStateException(
            "No empty field available in world $worldId for coordinate ${preferredCoordinate.x},${preferredCoordinate.y}"
        )

        return selectedField.fieldId
    }

    fun isSelectableField(field: ServerField): Boolean = !field.active

    /**
     * Creates a server world and loads its real fields without occupying one of them.
     * A field is only occupied later, when the user selects its coordinate in the UI.
     */
    suspend fun prepareWorld(
        columns: Int = defaultColumns,
        rows: Int = defaultRows,
        fieldHeight: Int = defaultFieldHeight,
        fieldWidth: Int = defaultFieldWidth,
        deleteToken: String = defaultDeleteToken
    ): List<ServerField> {
        check(!closed) { "ServerConnectionClient has already been closed." }
        check(currentFieldId == null) { "Cannot prepare another world while a field is connected." }
        clearTransitionOwnership()
        currentWorldFieldSize = WorldFieldSize(width = fieldWidth, height = fieldHeight)

        val worldId = createWorld(columns, rows, fieldHeight, fieldWidth, deleteToken)
        val fields = loadWorldFields(worldId)
        currentWorldId = worldId
        currentWorldDimensions = WorldDimensions(columns = columns, rows = rows)
        currentWorldFields = fields
        return fields
    }

    suspend fun prepareCreatedWorld(
        worldId: String,
        columns: Int,
        rows: Int,
        fieldHeight: Int = defaultFieldHeight,
        fieldWidth: Int = defaultFieldWidth
    ): List<ServerField> {
        check(!closed) { "ServerConnectionClient has already been closed." }
        check(currentFieldId == null) { "Cannot prepare another world while a field is connected." }
        clearTransitionOwnership()
        currentWorldFieldSize = WorldFieldSize(width = fieldWidth, height = fieldHeight)

        val fields = loadWorldFields(worldId)
        currentWorldId = worldId
        currentWorldDimensions = WorldDimensions(columns = columns, rows = rows)
        currentWorldFields = fields
        return fields
    }

    suspend fun prepareExistingWorld(world: WorldProperties): List<ServerField> {
        check(!closed) { "ServerConnectionClient has already been closed." }
        check(currentFieldId == null) { "Cannot prepare another world while a field is connected." }
        clearTransitionOwnership()
        currentWorldFieldSize = WorldFieldSize(width = world.fieldWidth, height = world.fieldHeight)

        val fields = loadWorldFields(world.worldId)
        currentWorldId = world.worldId
        currentWorldDimensions = WorldDimensions(columns = world.columns, rows = world.rows)
        currentWorldFields = fields
        return fields
    }

    /** Reloads the fields of the prepared world so occupied coordinates stay current. */
    suspend fun refreshWorldFields(): List<ServerField> {
        val worldId = currentWorldId ?: return emptyList()
        val fields = loadWorldFields(worldId)
        currentWorldFields = fields.map { field ->
            if (field.fieldId == currentFieldId) field.copy(active = true) else field
        }
        return currentWorldFields
    }

    /**
     * Connects this table to one concrete field selected by the user.
     * The connection is published as successful only after the server ACKNOWLEDGMENT.
     */
    suspend fun connectToField(fieldId: String): String = connectionMutex.withLock {
        check(!closed) { "ServerConnectionClient has already been closed." }
        check(currentFieldId == null) { "This table is already connected to field $currentFieldId." }
        check(!connectionOpen) { "A server connection is already open." }

        val field = currentWorldFields.firstOrNull { it.fieldId == fieldId }
            ?: throw IllegalArgumentException("Field $fieldId does not belong to the prepared world.")
        check(!field.active) { "Field $fieldId is already occupied." }

        openFieldConnectionLocked(fieldId)
    }

    /**
     * Switches from the currently connected field to a new field without closing the HTTP client.
     * The target is verified over HTTP before the current WebSocket field registration is released.
     */
    suspend fun switchToField(world: WorldProperties, fieldId: String): String = connectionMutex.withLock {
        check(!closed) { "ServerConnectionClient has already been closed." }
        require(fieldId.isNotBlank()) { "fieldId must not be blank" }

        if (currentWorldId == world.worldId && currentFieldId == fieldId) {
            return@withLock fieldId
        }

        val oldWorldId = currentWorldId
        val oldWorldDimensions = currentWorldDimensions
        val oldWorldFieldSize = currentWorldFieldSize
        val oldWorldFields = currentWorldFields
        val oldFieldId = currentFieldId

        currentWorldFieldSize = WorldFieldSize(width = world.fieldWidth, height = world.fieldHeight)
        val targetFields = loadWorldFields(world.worldId)
        val targetField = targetFields.firstOrNull { it.fieldId == fieldId }
            ?: throw IllegalArgumentException("Field $fieldId does not belong to world ${world.worldId}.")
        check(!targetField.active) { "Field $fieldId is already occupied." }

        disconnectCurrentFieldLocked()
        clearTransitionOwnership()

        currentWorldId = world.worldId
        currentWorldDimensions = WorldDimensions(columns = world.columns, rows = world.rows)
        currentWorldFields = targetFields

        try {
            return@withLock openFieldConnectionLocked(fieldId)
        } catch (switchFailure: Throwable) {
            currentWorldId = oldWorldId
            currentWorldDimensions = oldWorldDimensions
            currentWorldFieldSize = oldWorldFieldSize
            currentWorldFields = oldWorldFields

            if (oldWorldId != null && oldWorldDimensions != null && oldFieldId != null) {
                val rollbackFields = runCatching { loadWorldFields(oldWorldId) }
                    .getOrElse { oldWorldFields }
                currentWorldFields = rollbackFields
                val rollbackResult = runCatching {
                    openFieldConnectionLocked(oldFieldId)
                }
                if (rollbackResult.isFailure) {
                    currentFieldId = null
                    connectionOpen = false
                    throw IllegalStateException(
                        "Field switch failed and rollback to $oldFieldId failed.",
                        switchFailure
                    )
                }
            }

            throw switchFailure
        }
    }

    /**
     * Reconnects to the world and field that were active before a connection drop.
     * The previous world is validated via HTTP before the WebSocket registration is retried.
     */
    suspend fun reconnectToLastField(): String = connectionMutex.withLock {
        check(!closed) { "ServerConnectionClient has already been closed." }
        check(currentFieldId == null) { "This table is already connected to field $currentFieldId." }
        check(!connectionOpen) { "A server connection is already open." }

        val worldId = lastConnectedWorldId
            ?: throw IllegalStateException("No previous world available for reconnect.")
        val fieldId = lastConnectedFieldId
            ?: throw IllegalStateException("No previous field available for reconnect.")

        val fields = loadWorldFields(worldId)
        check(fields.any { it.fieldId == fieldId }) {
            "Previous field $fieldId is no longer part of world $worldId."
        }

        currentWorldId = worldId
        currentWorldDimensions = lastConnectedWorldDimensions
        currentWorldFields = fields

        openFieldConnectionLocked(fieldId)
    }

    private suspend fun openFieldConnectionLocked(fieldId: String): String {
        connectingFieldId = fieldId
        val session = client.webSocketSession(urlString = websocketUrl())
        websocketSession = session

        return try {
            session.send(Frame.Text(json.encodeToString(FieldConnectMessage(fieldId = fieldId))))
            awaitSuccessfulConnectAcknowledgment(session)

            currentFieldId = fieldId
            currentWorldFields = currentWorldFields.map { existing ->
                if (existing.fieldId == fieldId) existing.copy(active = true) else existing
            }
            lastConnectedWorldId = currentWorldId
            lastConnectedFieldId = fieldId
            lastConnectedWorldDimensions = currentWorldDimensions
            connectionOpen = true
            closeRequested = false
            connectingFieldId = null
            incomingJob = scope.launch {
                val wasConnected = connectionOpen
                try {
                    session.incoming.consumeEach { frame ->
                        if (frame is Frame.Text) {
                            try {
                                handleIncomingMessage(frame.readText(), fieldId)
                            } catch (cause: Throwable) {
                                debugLog {
                                    "[ServerConnection] Failed to process server message: ${cause.message}"
                                }
                            }
                        }
                    }
                } finally {
                    connectionOpen = false
                    currentFieldId = null
                    clearTransitionOwnership()
                    currentWorldFields = currentWorldFields.map { existing ->
                        if (existing.fieldId == fieldId) existing.copy(active = false) else existing
                    }
                    websocketSession = null
                    if (wasConnected && !closeRequested) {
                        ServerConnectionService.reportConnectionLost(
                            previousWorldId = lastConnectedWorldId,
                            previousFieldId = lastConnectedFieldId
                        )
                    }
                }
            }
            fieldId
        } catch (cause: Throwable) {
            connectingFieldId = null
            websocketSession = null
            runCatching {
                session.close(CloseReason(CloseReason.Codes.NORMAL, "FIELD_CONNECT_FAILED"))
            }
            throw cause
        }
    }

    /**
     * Returns the status of the server connection
     *
     * Input: None
     *
     * Output: connectionOpen: Bool - status of the connection (true => connection is active)
     */
    fun checkConnectionStatus(): Boolean {
        return connectionOpen
    }

    /**
     * Returns the current fieldId
     *
     * Input: None
     *
     * Output: currentFieldId: String - ID of the field this table is currently assigned to
     */
    fun getConnectedFieldId(): String? = currentFieldId

    /** Returns the matrix size of the world containing the connected field. */
    fun getConnectedWorldDimensions(): WorldDimensions? = currentWorldDimensions

    /** Returns the latest fields loaded from the server for the displayed matrix. */
    fun getWorldFields(): List<ServerField> = currentWorldFields

    fun getCurrentWorldId(): String? = currentWorldId

    fun getLastConnectedWorldId(): String? = lastConnectedWorldId

    fun getLastConnectedFieldId(): String? = lastConnectedFieldId

    private suspend fun handleIncomingMessage(messageText: String, connectedFieldId: String) {
        val msg = try {
            json.decodeFromString<WebSocketMessage>(messageText)
        } catch (cause: Throwable) {
            debugLog { "[ServerConnection] Ignored invalid server message: ${cause.message}" }
            return
        }

        when(msg.type){
            "VEHICLE_ARRIVAL" -> {
                debugLog { "Fahrzeug angekommen" }
                onVehicleSource?.invoke(msg)
            }
            "TRANSITION_ADDED"->{
                val worldId = currentWorldId ?: run {
                    debugLog { "[ServerConnection] Ignored TRANSITION_ADDED without current world." }
                    return
                }
                val fieldId = msg.fieldId ?: connectedFieldId
                val nodeId = msg.transitionNodeId ?: run {
                    debugLog { "[ServerConnection] Ignored TRANSITION_ADDED without transitionNodeId." }
                    return
                }
                val transition = runCatching {
                    loadTransition(worldId, fieldId, nodeId)
                }.getOrElse { cause ->
                    debugLog {
                        "[ServerConnection] Could not load transition $nodeId: ${cause.message}"
                    }
                    return
                }
                applyServerTransition(transition)
            }
        }
    }

    private suspend fun applyServerTransition(serverTransition: ServerTransition) {
        currentWorldFields = currentWorldFields.map { field ->
            if (field.fieldId == serverTransition.fromFieldId ||
                field.fieldId == serverTransition.toFieldId
            ) {
                field.copy(
                    fieldTransitions = field.fieldTransitions
                        .filterNot { it.nodeId == serverTransition.nodeId } + serverTransition
                )
            } else {
                field
            }
        }

        val activeLevel = level
        val fieldId = currentFieldId
        if (
            activeLevel != null &&
            fieldId != null &&
            (fieldId == serverTransition.fromFieldId || fieldId == serverTransition.toFieldId)
        ) {
            val graph = activeLevel.getRoadNetwork().getGraph() ?: Graph().also(activeLevel::attachGraph)
            connectTransitionToGraph(serverTransition, graph)
        }
        transitionAddedListener?.invoke(serverTransition)
    }

    /**
     * Materializes a server transition in the current graph and connects it to the
     * matching road end in both directions. Re-detected graphs receive a fresh
     * Point/Edge representation while the server node ID stays unchanged.
     */
    internal fun connectTransitionToGraph(
        serverTransition: ServerTransition,
        graph: Graph,
        preferredRoadEnd: Point? = null
    ): Transition? {
        val activeLevel = level ?: return null
        val fieldId = currentFieldId ?: return null
        if (fieldId != serverTransition.fromFieldId && fieldId != serverTransition.toFieldId) return null

        val transition = activeLevel.getTransitions().firstOrNull {
            it.nodeId == serverTransition.nodeId && it.getGraph() === graph
        } ?: runCatching {
            serverTransition.toDomainTransition(fieldId, currentWorldFields, graph)
        }.getOrElse { cause ->
            debugLog {
                "[ServerConnection] Could not materialize transition ${serverTransition.nodeId}: ${cause.message}"
            }
            return null
        }.also(activeLevel::replaceTransition)

        reconnectTransitionWithCleanInnerStub(
            graph = graph,
            transition = transition,
            preferredRoadEnd = preferredRoadEnd
        )
        return transition
    }

    private fun reconnectTransitionWithCleanInnerStub(
        graph: Graph,
        transition: Transition,
        preferredRoadEnd: Point?
    ) {
        val side = transitionEdgeSide(transition) ?: return
        removeExistingTransitionEdges(graph, transition)

        val stubEnd = createTransitionStubEnd(graph, transition, side)
        removeOuterTransitionArtifacts(graph, transition, side, stubEnd)

        val innerTarget = preferredRoadEnd
            ?.takeIf { candidate ->
                candidate.getGraph() === graph &&
                    candidate.getElevation() == transition.getElevation() &&
                    candidate !is Source &&
                    candidate !is Sink &&
                    candidate !is Transition &&
                    isInsideOrAtStub(candidate, side, stubEnd)
            }
            ?: findInnerTransitionTarget(graph, transition, side, stubEnd)
            ?: run {
                graph.removePoint(stubEnd)
                return
            }

        addSingleEdge(graph, transition, stubEnd)
        addSingleEdge(graph, stubEnd, innerTarget)
    }

    private fun transitionEdgeSide(transition: Transition): TransitionEdgeSide? {
        val tableWidth = Constants.ROAD_DETECTION_TABLE_WIDTH_CM
        val tableHeight = Constants.ROAD_DETECTION_TABLE_HEIGHT_CM
        val tolerance = Constants.SERVER_TRANSITION_EDGE_TOLERANCE_CM

        return when {
            transition.getX() <= tolerance -> TransitionEdgeSide.LEFT
            transition.getX() >= tableWidth - tolerance -> TransitionEdgeSide.RIGHT
            transition.getY() <= tolerance -> TransitionEdgeSide.TOP
            transition.getY() >= tableHeight - tolerance -> TransitionEdgeSide.BOTTOM
            else -> null
        }
    }

    private fun createTransitionStubEnd(
        graph: Graph,
        transition: Transition,
        side: TransitionEdgeSide
    ): Point {
        val stubLength = Constants.SERVER_TRANSITION_STUB_LENGTH_CM
        val tableWidth = Constants.ROAD_DETECTION_TABLE_WIDTH_CM
        val tableHeight = Constants.ROAD_DETECTION_TABLE_HEIGHT_CM
        val x = transition.getX()
        val y = transition.getY()

        val stubX = when (side) {
            TransitionEdgeSide.LEFT -> (x + stubLength).coerceAtMost(tableWidth)
            TransitionEdgeSide.RIGHT -> (x - stubLength).coerceAtLeast(0.0)
            TransitionEdgeSide.TOP,
            TransitionEdgeSide.BOTTOM -> x
        }
        val stubY = when (side) {
            TransitionEdgeSide.TOP -> (y + stubLength).coerceAtMost(tableHeight)
            TransitionEdgeSide.BOTTOM -> (y - stubLength).coerceAtLeast(0.0)
            TransitionEdgeSide.LEFT,
            TransitionEdgeSide.RIGHT -> y
        }

        return Point(stubX, stubY, transition.getElevation(), graph)
    }

    private fun removeExistingTransitionEdges(graph: Graph, transition: Transition) {
        graph.getEdges()
            .filter { edge -> edge.touches(transition) }
            .toList()
            .forEach(graph::removeEdge)
    }

    private fun removeOuterTransitionArtifacts(
        graph: Graph,
        transition: Transition,
        side: TransitionEdgeSide,
        stubEnd: Point
    ) {
        val pointsToRemove = graph.getPoints()
            .filter { point ->
                point !is Source &&
                    point !is Sink &&
                    point !is Transition &&
                    point !== stubEnd &&
                    point.getElevation() == transition.getElevation() &&
                    isInTransitionCleanupCorridor(point, transition, side) &&
                    isOutsideStub(point, side, stubEnd)
            }
            .toSet()

        if (pointsToRemove.isEmpty()) return

        graph.getEdges()
            .filter { edge ->
                edge.getStartPoint() in pointsToRemove || edge.getEndPoint() in pointsToRemove
            }
            .toList()
            .forEach(graph::removeEdge)

        pointsToRemove.forEach(graph::removePoint)
    }

    private fun findInnerTransitionTarget(
        graph: Graph,
        transition: Transition,
        side: TransitionEdgeSide,
        stubEnd: Point
    ): Point? {
        return graph.getPoints()
            .asSequence()
            .filter { point ->
                point !is Source &&
                    point !is Sink &&
                    point !is Transition &&
                    point !== stubEnd &&
                    point.getElevation() == transition.getElevation() &&
                    isInsideOrAtStub(point, side, stubEnd)
            }
            .map { point -> point to point.distanceTo(stubEnd) }
            .filter { (_, distance) -> distance <= Constants.SERVER_TRANSITION_INNER_CONNECT_MAX_DISTANCE_CM }
            .minByOrNull { (_, distance) -> distance }
            ?.first
    }

    private fun isInTransitionCleanupCorridor(
        point: Point,
        transition: Transition,
        side: TransitionEdgeSide
    ): Boolean {
        val halfWidth = Constants.SERVER_TRANSITION_EDGE_CLEANUP_HALF_WIDTH_CM
        return when (side) {
            TransitionEdgeSide.LEFT,
            TransitionEdgeSide.RIGHT -> abs(point.getY() - transition.getY()) <= halfWidth
            TransitionEdgeSide.TOP,
            TransitionEdgeSide.BOTTOM -> abs(point.getX() - transition.getX()) <= halfWidth
        }
    }

    private fun isOutsideStub(point: Point, side: TransitionEdgeSide, stubEnd: Point): Boolean {
        return when (side) {
            TransitionEdgeSide.LEFT -> point.getX() < stubEnd.getX()
            TransitionEdgeSide.RIGHT -> point.getX() > stubEnd.getX()
            TransitionEdgeSide.TOP -> point.getY() < stubEnd.getY()
            TransitionEdgeSide.BOTTOM -> point.getY() > stubEnd.getY()
        }
    }

    private fun isInsideOrAtStub(point: Point, side: TransitionEdgeSide, stubEnd: Point): Boolean {
        return when (side) {
            TransitionEdgeSide.LEFT -> point.getX() >= stubEnd.getX()
            TransitionEdgeSide.RIGHT -> point.getX() <= stubEnd.getX()
            TransitionEdgeSide.TOP -> point.getY() >= stubEnd.getY()
            TransitionEdgeSide.BOTTOM -> point.getY() <= stubEnd.getY()
        }
    }

    private fun addSingleEdge(graph: Graph, first: Point, second: Point) {
        if (first === second) return
        graph.addEdge(Edge(first, second, first.distanceTo(second), graph))
    }

    private fun Edge.touches(point: Point): Boolean =
        getStartPoint() === point || getEndPoint() === point

    private fun debugLog(message: () -> String) {
        if (Constants.DEBUG_SIMULATION) {
            println(message())
        }
    }

    /**
     * Closes the server connection if it is currently open by sending a FIELD_DISCONNECT
     *
     * Input: None
     *
     * Output: None
     */
    suspend fun close() {
        if (closed) return
        closeRequested = true

        disconnectCurrentFieldLocked(keepCloseRequested = true)
        clearTransitionOwnership()

        currentWorldId = null
        currentWorldDimensions = null
        currentWorldFieldSize = null
        currentWorldFields = emptyList()
        runCatching { client.close() }
        scope.cancel()
        closed = true
    }

    private suspend fun disconnectCurrentFieldLocked(
        keepCloseRequested: Boolean = false
    ) {
        closeRequested = true
        val session = websocketSession
        val fieldId = currentFieldId

        if (session != null) {
            if (fieldId != null) {
                runCatching {
                    session.send(Frame.Text(json.encodeToString(FieldDisconnectMessage(fieldId = fieldId))))
                }
            }

            runCatching {
                session.close(CloseReason(CloseReason.Codes.NORMAL, "FIELD_DISCONNECT"))
            }
        }

        runCatching {
            incomingJob?.cancelAndJoin()
        }
        incomingJob = null
        websocketSession = null
        currentFieldId = null
        clearTransitionOwnership()
        if (fieldId != null) {
            currentWorldFields = currentWorldFields.map { existing ->
                if (existing.fieldId == fieldId) existing.copy(active = false) else existing
            }
        }
        connectingFieldId = null
        connectionOpen = false
        if (!keepCloseRequested) {
            closeRequested = false
        }
    }

    private suspend fun awaitSuccessfulConnectAcknowledgment(
        session: DefaultClientWebSocketSession
    ) {
        try {
            withTimeout(10_000.milliseconds) {
                while (true) {
                    val frame = session.incoming.receive()
                    if (frame !is Frame.Text) continue

                    val response = json.decodeFromString<ServerResponseMessage>(frame.readText())
                    if (response.acceptsFieldConnection()) return@withTimeout
                }
            }
        } catch (cause: TimeoutCancellationException) {
            throw ServerConnectionAcknowledgmentTimeoutException(cause)
        }
    }

    /**
     * Normalizes the URL to not be dependent on an exact start- and end-string
     */
    private fun websocketUrl(): String {
        val path = "/ws/fields"
        val normalizedBaseUrl = httpBaseUrl.trimEnd('/')
        return when {
            normalizedBaseUrl.startsWith("https://") ->
                normalizedBaseUrl.replaceFirst("https://", "wss://") + path

            normalizedBaseUrl.startsWith("http://") ->
                normalizedBaseUrl.replaceFirst("http://", "ws://") + path

            else -> "wss://$normalizedBaseUrl$path"
        }
    }

    /**
     * Validates the input parameters to stay in the documentations given bounds
     */
    private fun validateWorldParameters(
        columns: Int,
        rows: Int,
        fieldHeight: Int,
        fieldWidth: Int,
        deleteToken: String
    ) {
        require(columns in 2..10) { "columns must be between 2 and 10" }
        require(rows in 2..10) { "rows must be between 2 and 10" }
        require(fieldHeight in 10..200) { "fieldHeight must be between 10 and 200" }
        require(fieldWidth in 10..200) { "fieldWidth must be between 10 and 200" }
        require(deleteToken.isNotBlank()) { "deleteToken must not be blank" }
    }

    /**
     * Sends a vehicle to a connected field via WebSocket when it leaves through a transition.
     * Serializes vehicle state and target transition so it can be reconstructed remotely.
     */
    suspend fun vehicleDeparture(
        vehicle: Vehicle,
        transition: Transition
    ) {

        val session = websocketSession

        val vehicleJson = buildJsonObject {
            put("type",vehicle.getType().getName())
            put("color", buildJsonObject {
                put("r", vehicle.getColor().toRGBA().r)
                put("g", vehicle.getColor().toRGBA().g)
                put("b", vehicle.getColor().toRGBA().b)
                put("a", vehicle.getColor().toRGBA().a)
            })
            put("currentSpeed", vehicle.getCurrentSpeed())
        }
        if (session != null) {
            val msg = WebSocketMessage(
                type = "VEHICLE_DEPARTURE",
                transitionNodeId = transition.nodeId,
                fromFieldId = this.currentFieldId,
                toFieldId = transition.toField,
                level = 0,
                vehicleProperties = vehicleJson
            )
            val msgJson = Json.encodeToString(msg)

            session.send(Frame.Text(msgJson))
        }
    }

    private fun TransitionPoint.toServerRequestCoordinate(
        fieldSize: WorldFieldSize
    ): TransitionCreationCoordinate = TransitionCreationCoordinate(
        x = (x * fieldSize.width).roundToInt(),
        y = (y * fieldSize.height).roundToInt()
    )

    private fun parseServerFields(bodyText: String): List<ServerField> =
        json.parseToJsonElement(bodyText).jsonArray.map { element ->
            parseServerField(element.jsonObject)
        }

    private fun parseServerField(fieldObject: JsonElement): ServerField {
        val fieldJson = fieldObject.jsonObject
        val transitions = fieldJson["fieldTransitions"]
            ?.jsonArray
            ?.mapNotNull { transitionElement ->
                parseServerTransition(transitionElement.jsonObject, allowSkippingIfAbsolute = true)
            }
            .orEmpty()

        return ServerField(
            fieldId = fieldJson.requiredString("fieldId"),
            active = fieldJson.requiredBoolean("active"),
            coordinate = FieldCoordinate(
                x = fieldJson.requiredInt("coordinate", "x"),
                y = fieldJson.requiredInt("coordinate", "y")
            ),
            parentWorldId = fieldJson.requiredString("parentWorldId"),
            fieldQuellen = fieldJson["fieldQuellen"]?.jsonArray?.toList().orEmpty(),
            fieldTransitions = transitions
        )
    }

    private fun parseServerTransition(bodyText: String): ServerTransition? =
        parseServerTransition(json.parseToJsonElement(bodyText), allowSkippingIfAbsolute = false)

    private fun parseServerTransition(
        transitionObject: JsonElement,
        allowSkippingIfAbsolute: Boolean = false
    ): ServerTransition? {
        val transitionJson = transitionObject.jsonObject
        val coordinate = parseTransitionPoint(
            transitionJson.requiredObject("coordinate"),
            allowSkippingIfAbsolute = allowSkippingIfAbsolute
        ) ?: return null

        return ServerTransition(
            nodeId = transitionJson.requiredString("nodeId"),
            fromFieldId = transitionJson.requiredString("fromFieldId"),
            toFieldId = transitionJson.requiredString("toFieldId"),
            coordinate = coordinate,
            biDirectionalWay = transitionJson.requiredBoolean("biDirectionalWay"),
            level = transitionJson.requiredInt("level")
        )
    }

    private fun parseTransitionPoint(
        coordinateObject: JsonObject,
        allowSkippingIfAbsolute: Boolean
    ): TransitionPoint? {
        val rawX = coordinateObject.requiredDouble("x")
        val rawY = coordinateObject.requiredDouble("y")

        if (rawX in 0.0..1.0 && rawY in 0.0..1.0) {
            return TransitionPoint(rawX, rawY)
        }

        val fieldSize = currentWorldFieldSize ?: return if (allowSkippingIfAbsolute) null else {
            throw IllegalStateException(
                "Transition coordinate is absolute, but no world field size is available to normalize it."
            )
        }

        return TransitionPoint(
            x = rawX / fieldSize.width,
            y = rawY / fieldSize.height
        )
    }

    private fun JsonObject.requiredString(key: String): String =
        this[key]?.jsonPrimitive?.content ?: error("Missing required string field '$key'.")

    private fun JsonObject.requiredBoolean(key: String): Boolean =
        this[key]?.jsonPrimitive?.content?.let {
            when (it) {
                "true" -> true
                "false" -> false
                else -> error("Field '$key' must be boolean, was '$it'.")
            }
        } ?: error("Missing required boolean field '$key'.")

    private fun JsonObject.requiredInt(key: String): Int =
        this[key]?.jsonPrimitive?.content?.toIntOrNull()
            ?: error("Missing required integer field '$key'.")

    private fun JsonObject.requiredInt(parentKey: String, childKey: String): Int =
        this[parentKey]?.jsonObject?.get(childKey)?.jsonPrimitive?.content?.toIntOrNull()
            ?: error("Missing required integer field '$parentKey.$childKey'.")

    private fun JsonObject.requiredObject(key: String): JsonObject =
        this[key]?.jsonObject ?: error("Missing required object field '$key'.")

    private fun JsonObject.requiredDouble(key: String): Double =
        this[key]?.jsonPrimitive?.content?.toDoubleOrNull()
            ?: error("Missing required number field '$key'.")
}
