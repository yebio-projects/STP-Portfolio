package scenes

import service.renderer.VehicleBitmapCache
import service.SimulationController
import service.server.ServerConnectionClient
import service.server.ServerConnectionService
import service.server.ServerTransitionDetectionCoordinator
import korlibs.image.color.Colors
import korlibs.image.color.RGBA
import korlibs.image.format.readBitmap
import korlibs.image.text.TextAlignment
import korlibs.io.file.std.resourcesVfs
import korlibs.korge.scene.Scene
import korlibs.korge.ui.uiButton
import korlibs.korge.ui.uiContainer
import korlibs.korge.view.Container
import korlibs.korge.view.SContainer
import korlibs.korge.view.roundRect
import korlibs.korge.view.image
import korlibs.korge.view.position
import korlibs.korge.view.Text
import korlibs.korge.view.circle
import korlibs.korge.view.text
import korlibs.math.geom.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import utils.UI
import utils.Strings
import utils.localizedText
import utils.renderButton
import utils.shouldRenderProjectionInteractSquare
import model.*
import model.Point
import service.camera.SharedCameraService
import service.camera.RoadDetectionController
import service.renderer.SimulationWeather
import service.camera.ProjectionButtonRegistry
import service.camera.ProjectionInputController
import service.renderer.drawGraphToBitmap
import service.renderer.createTableScreenTransform
import service.renderer.extendRoadDeadEndsToLevelEndpoints
import utils.Constants
import service.renderer.startLevel
import service.renderer.sinkDirectionDegrees
import service.renderer.SourceConfigService
import service.renderer.refreshConnectionWarnings
import service.renderer.refreshTransitionPoints
import utils.ColorMode
import utils.Colorization
import utils.Colorization.currentColorMode
import utils.clickedByMouseOrProjection
import utils.UI.DARK_MODE_BUTTON_BORDER
import utils.UI.SQUARE_OFFSET
import utils.ProjectionInputMode
import kotlin.collections.zipWithNext

private fun Graph.hasRoads(): Boolean {
    return getEdges().isNotEmpty()
}

// This is the main screen where the building phase and simulation will take place
class RoadViewScene(
    private var graph: Graph? = null,
    private val level: Level
) : Scene() {
    private var transitionListenerClient: ServerConnectionClient? = null

    private val cameraRoadDetectionService =
        SharedCameraService.cameraRoadDetectionService         // Service for the Road Detection with a camera
    private val roadDetectionController =
        RoadDetectionController(cameraRoadDetectionService)        // Controller for the Road Detection Service

    private var roadDetectionOverlay: Container? = null

    /**
     * stops the controller, when this Scene is destroyed
     */
    override suspend fun sceneAfterDestroy() {
        roadDetectionController.stop()
        clearTransitionAddedListener()
    }

    /**
     * stops the controller, when the scene is changed.
     */
    override suspend fun sceneBeforeLeaving() {
        roadDetectionController.stop()
        clearTransitionAddedListener()
    }

    /**
     * Builds the complete UI, the road view, and the control elements of the scene.
     */
    override suspend fun SContainer.sceneMain() {
        ProjectionButtonRegistry.clear()
        ProjectionInputController.start(this)
        Colorization.simulationRoadColorsActive = false

        val vehicleBitmaps = VehicleBitmapCache.load()

        // Starts graph logic, including drawing sinks, sources and the graph
        // First attempt: use the graph passed directly to RoadViewScene.
        val initialGraph = graph
        // If not : Take the graph from the level, but only if it has roads/edges.
            ?: level.getRoadNetwork().getGraph()?.takeIf { it.hasRoads() }
            // if not, Create an empty graph.
            ?: Graph()
        // This is important for saving later. The scene itself also stores this graph.
        if (initialGraph.hasRoads()) {
            level.attachGraph(initialGraph)
            this@RoadViewScene.graph = initialGraph
        }
        val graphVals = startLevel(level, initialGraph, vehicleBitmaps)
        var transform = graphVals.transform
        var activeGraph = graphVals.graph
        var graphSources = graphVals.graphSources
        var sink = graphVals.graphSinks
        val weatherLayer = graphVals.weatherLayer
        val simulationLayer = graphVals.simulationLayer
        val transitionLayer = graphVals.transitionLayer
        val drawContainers = graphVals.conts
        val warningLayer = graphVals.warningLayer
        val roadNetworkLayer = graphVals.roadNetworkLayer
        val levelSources = level.getSources()

        roadDetectionOverlay = uiContainer {
            circle(10.0, Colorization.roadDetectionOverlay).position(1040, 30)
        }
        roadDetectionOverlay?.visible = false

        fun visibleTransitionsForConnectedField(): List<Transition> {
            val fieldId = transitionListenerClient
                ?.getConnectedFieldId()
                ?.takeIf { it.isNotBlank() }
                ?: return level.getTransitions()

            return level.getTransitions().filter { transition ->
                transition.fromField == fieldId || transition.toField == fieldId
            }
        }

        fun refreshVisibleTransitions() {
            transitionLayer.refreshTransitionPoints(
                transitions = visibleTransitionsForConnectedField(),
                transform = transform
            )
        }

        val serverTransitionCoordinator = ServerConnectionService.activeOnlineClient()?.let { client ->
            client.setLevel(level)
            transitionListenerClient = client
            client.getConnectedFieldId()
                ?.takeIf { it.isNotBlank() }
                ?.let(level::removeTransitionsNotBelongingToField)
            client.setTransitionAddedListener { serverTransition ->
                val connectedFieldId = client.getConnectedFieldId()
                    ?.takeIf { it.isNotBlank() }
                    ?: return@setTransitionAddedListener
                if (
                    serverTransition.fromFieldId != connectedFieldId &&
                    serverTransition.toFieldId != connectedFieldId
                ) {
                    return@setTransitionAddedListener
                }

                withContext(Dispatchers.Main) {
                    refreshVisibleTransitions()
                    activeGraph.orientEdgesFromSources(
                        graphSources,
                        sink,
                        level.getTransitions()
                    )
                }
            }
            refreshVisibleTransitions()
            ServerTransitionDetectionCoordinator(client)
        }

        val xDist = Constants.ROAD_VIEW_EDGE_DISTANCE            // Distance from the edges of the screen on the x-Axis
        val extenderWidth = Constants.ROAD_VIEW_EXTENDER_WIDTH   // Width of the +/- button
        var simulationController: SimulationController? =
            null   // Initiate but don't yet start the Simulation Controller
        var simulationRunning = false
        var simulationStartInProgress = false
        var roadDetectionRunning = false
        val simulationWeather = SimulationWeather(weatherLayer)

        //var symbol = text("")

        val simulationResultText = text("", color = Colorization.buttonText) {
            position(40.0, 120.0)
            textSize = 24.0
            visible = false
        }
        val roadDetectionStatusText = text("", color = Colors.WHITE) {
            position(860.0, 32.0)
            textSize = 20.0
            visible = false
        }

        fun showRoadDetectionStatus(message: String?, color: RGBA = Colors.WHITE) {
            if (message.isNullOrBlank()) {
                roadDetectionStatusText.visible = false
                return
            }

            roadDetectionStatusText.text = message
            roadDetectionStatusText.color = color
            roadDetectionStatusText.visible = true
        }

        fun refreshWeatherVisualization() {
            simulationWeather.applyCurrentWeather()
        }

        fun reloadRoadNetwork(detectedGraph: Graph) {
            if (simulationRunning) {
                if (Constants.DEBUG_SIMULATION) println(Strings.simulationAlreadyRunning)
                return
            }

            Colorization.simulationRoadColorsActive = false
            transform = createTableScreenTransform(UI.WINDOW_WIDTH, UI.WINDOW_HEIGHT)

            /*
 * Reposition transition markers whenever the graph transform changes.
 */
            transitionLayer.refreshTransitionPoints(
                transitions = visibleTransitionsForConnectedField(),
                transform = transform
            )
            extendRoadDeadEndsToLevelEndpoints(level, detectedGraph, transform)
            graphSources = level.getSources().map { source ->
                Source(
                    x = transform.graphX(source.getScreenX()),
                    y = transform.graphY(source.getScreenY()),
                    elevation = source.getElevation(),
                    direction = source.getDirection(),
                    spawnCount = source.getSpawnCount(),
                    vehicleSpawnQueue = source.getVehicleSpawnQueue().toMutableList(),
                    graph = Graph(),
                    screenX = source.getScreenX(),
                    screenY = source.getScreenY()
                )
            }
            sink = level.getSinks().map { levelSink ->
                Sink(
                    x = transform.graphX(levelSink.getScreenX()),
                    y = transform.graphY(levelSink.getScreenY()),
                    elevation = levelSink.getElevation(),
                    color = levelSink.getColor(),
                    receivedCount = levelSink.getReceivedCount(),
                    graph = Graph(),
                    screenX = levelSink.getScreenX(),
                    screenY = levelSink.getScreenY()
                )
            }

            if (detectedGraph.getEdges().isNotEmpty()) {
                detectedGraph.orientEdgesFromSources(
                    graphSources,
                    sink,
                    level.getTransitions()
                )
            }

            roadNetworkLayer.removeChildren()
            roadNetworkLayer.image(drawGraphToBitmap(detectedGraph, UI.WINDOW_WIDTH, UI.WINDOW_HEIGHT, transform))

            // Only replace the Level state after the redraw above has completed successfully.
            level.attachGraph(detectedGraph)
            activeGraph = detectedGraph
            this@RoadViewScene.graph = detectedGraph
            serverTransitionCoordinator?.let { coordinator ->
                launch {
                    runCatching {
                        coordinator.synchronizeNewTransitions(
                            graph = detectedGraph,
                            sources = graphSources,
                            sinks = sink
                        )
                    }.onSuccess {
                        val transitions = level.getTransitions()

                        detectedGraph.orientEdgesFromSources(
                            graphSources,
                            sink,
                            transitions
                        )

                        transitionLayer.refreshTransitionPoints(
                            transitions = visibleTransitionsForConnectedField(),
                            transform = transform
                        )
                    }.onFailure { cause ->
                        if (Constants.DEBUG_SIMULATION) println("Transition synchronization failed: ${cause.message}")
                    }
                }
            }
            simulationResultText.visible = false
            roadDetectionStatusText.visible = false
        }

        var roadNetworkAlphaBeforeCapture = roadNetworkLayer.alpha

        fun hideProjectedRoadsForCapture() {
            if (!Constants.ROAD_DETECTION_HIDE_PROJECTED_ROADS_DURING_CAPTURE) return

            roadNetworkAlphaBeforeCapture = roadNetworkLayer.alpha
            roadNetworkLayer.alpha = Constants.ROAD_DETECTION_PROJECTED_ROAD_CAPTURE_ALPHA
        }

        fun restoreProjectedRoadsAfterCapture() {
            if (!Constants.ROAD_DETECTION_HIDE_PROJECTED_ROADS_DURING_CAPTURE) return

            roadNetworkLayer.alpha = roadNetworkAlphaBeforeCapture
        }

        refreshWeatherVisualization()

        var warningEntries: List<Pair<RoadViewWarning, Int>> = emptyList()
        var warningOverlay: Container? = null
        var warningErrorText: Text? = null
        var warningBgRect: Container? = null

        fun formatWarningText(entries: List<Pair<RoadViewWarning, Int>>): String {
            return entries.joinToString("\n") { (warning, count) ->
                val label = warning.localizedLabel()
                if (count > 1) "$label ($count)" else label
            }
        }

        val roadViewScene = this
        var extensionToggleSymbol: Text? = null

        fun setExtensionToggleSymbol(expanded: Boolean) {
            extensionToggleSymbol?.let { symbol ->
                symbol.text = if (expanded) "-" else "+"
                symbol.textSize = if (expanded) 52.0 else 40.0
            }
        }

        // Extendable buttons via logic below
        val extension = uiContainer extensionControls@{
            this.visible = false
            this.mouseEnabled = false
            this.scale = UI.SCALE
            val buttonDist = 10.0
            val roadViewButtonWidth =
                (UI.WINDOW_WIDTH - 2 * xDist - extenderWidth - 4 * buttonDist) / 4.0
            val roadViewButtonSize = Size(roadViewButtonWidth, UI.BUTTON_HEIGHT)

            fun buttonX(index: Int): Double {
                return xDist + index * (roadViewButtonWidth + buttonDist)
            }

            // Button to reload the RoadNetwork from one camera snapshot
            uiContainer {
                size = roadViewButtonSize
                position(buttonX(0), UI.Y_POS)

                // Button visuals
                renderButton(
                    width = roadViewButtonWidth,
                    textProvider = { Strings.startCameraDetection },
                    alphaVal = if (currentColorMode == ColorMode.DARK) 1.0 else UI.BUTTON_ALPHA
                )

                // Button logic
                val startCameraDetectionAction = {
                    when {
                        simulationRunning -> { if (Constants.DEBUG_SIMULATION) println(Strings.simulationAlreadyRunning) }
                        roadDetectionRunning -> { if (Constants.DEBUG_SIMULATION) println(Strings.roadDetectionRunning) }
                        else -> {
                            warningLayer.removeChildren()
                            warningOverlay?.visible = false
                            warningErrorText?.text = ""
                            warningEntries = emptyList()
                            showRoadDetectionStatus("${Strings.startCameraDetection} ...")
                            roadDetectionRunning = true
                            SourceConfigService.closeAll()
                            this@extensionControls.visible = false
                            this@extensionControls.mouseEnabled = false
                            setExtensionToggleSymbol(expanded = false)
                            roadDetectionOverlay?.visible = true

                            roadDetectionController.start(
                                scene = roadViewScene,
                                beforeCapture = ::hideProjectedRoadsForCapture,
                                afterCapture = ::restoreProjectedRoadsAfterCapture
                            ) { graph ->
                                reloadRoadNetwork(graph)
                            }
                        }
                    }
                }

                uiButton {
                    size = parent?.size!!
                    if (UI.HIDE_BUTTONS) {
                        this.alpha = 0.0
                    }
                }.clickedByMouseOrProjection(startCameraDetectionAction)
            }

            // Button to start the Simulation
            uiContainer {
                size = roadViewButtonSize
                position(buttonX(1), UI.Y_POS)

                // Error message that shows up when the sim button is pressed but getBestPath doesn't find a path
                val notice = localizedText(
                    { Strings.unreachableEndpoints },
                    UI.BUTTON_TEXT_SIZE - 2,
                    Colorization.warning,
                    alignment = TextAlignment.TOP_LEFT
                ) {
                    x = 0.0
                    y = -40.0
                    visible = false
                }

                fun simulationStartNotice(visible: Boolean) {
                    notice.visible = visible
                }

                // Button visuals
                renderButton(
                    width = roadViewButtonWidth,
                    textProvider = { Strings.startSimulation },
                    alphaVal = if (currentColorMode == ColorMode.DARK) 1.0 else UI.BUTTON_ALPHA
                )
                fun startSimulationAction() {
                    if (simulationRunning || simulationStartInProgress) {
                        if (Constants.DEBUG_SIMULATION) println(Strings.simulationAlreadyRunning)
                        return
                    }
                    roadDetectionRunning = false
                    roadDetectionController.stop()
                    roadDetectionOverlay?.visible = false
                    val extensionContainer = this.parent
                    if (activeGraph.getEdges().isEmpty()) {
                        if (Constants.DEBUG_SIMULATION) println(Strings.noRoadNetworkLoaded)
                        return
                    }

                    val errors = mutableListOf<RoadViewWarning>()

                    val visibleTransitions = visibleTransitionsForConnectedField()

                    if (
                        activeGraph.hasUnattachedTransition(visibleTransitions) ||
                        activeGraph.hasInvalidTransitionConnection(visibleTransitions)
                    ) {
                        errors.add(
                            RoadViewWarning.INVALID_TRANSITION_CONNECTION
                        )
                    }

                    warningLayer.refreshConnectionWarnings(
                        graphSources = graphSources,
                        graphSinks = sink,
                        transitions = visibleTransitions,
                        graph = activeGraph,
                        transform = transform
                    )

                    /* Error warning: unconnected source / sink */

                    val (unconnectedSources, unreachableSinks) = activeGraph.getUnconnectedEndpoints(
                        sources = graphSources,
                        sinks = sink,
                        transitions = visibleTransitions
                    )
                    unconnectedSources.forEach { _ ->
                        errors.add(RoadViewWarning.UNCONNECTED_SOURCE)
                    }
                    unreachableSinks.forEach { _ ->
                        errors.add(RoadViewWarning.UNCONNECTED_SINK)
                    }

                    /* Error warning: open roads */
                    val maxEndpointDistance = transform.graphDistance(
                        Constants.ROAD_VIEW_ENDPOINT_ALIGNMENT_SCREEN_DISTANCE
                    )
                    val openRoads = activeGraph.getOpenRoads(graphSources, sink, maxEndpointDistance)

                    openRoads.forEach { _ ->
                        errors.add(RoadViewWarning.OPEN_ROAD)
                    }

                    /* Error warning: invalid Source / Sink */

                    val maxLooseEndpointDistance =
                        maxEndpointDistance * Constants.ROAD_VIEW_ENDPOINT_VALIDATION_DISTANCE_MULTIPLIER

                    graphSources.forEach { source ->
                        if (!activeGraph.isEndpointCloseToRoad(
                                endpoint = source,
                                maxDistance = maxLooseEndpointDistance
                            )
                        ) {
                            errors.add(RoadViewWarning.INVALID_SOURCE_POSITION)
                        }
                    }
                    sink.forEach { graphSink ->
                        if (!activeGraph.isEndpointCloseToRoad(
                                endpoint = graphSink,
                                maxDistance = maxLooseEndpointDistance
                            )
                        ) {
                            errors.add(RoadViewWarning.INVALID_SINK_POSITION)
                        }
                    }

                    if (errors.isNotEmpty()) {
                        val deduplicatedErrors = errors
                            .groupBy { it }
                            .map { (warning, occurrences) ->
                                warning to occurrences.size
                            }
                        val lineHeight = 22.0
                        val padding = 10.0
                        warningBgRect!!.height = deduplicatedErrors.size * lineHeight + padding * 2
                        warningEntries = deduplicatedErrors
                        warningErrorText!!.text = formatWarningText(deduplicatedErrors)
                        warningOverlay!!.visible = true
                        return
                    }

                    warningOverlay!!.visible = false

                    activeGraph.orientEdgesFromSources(
                        graphSources,
                        sink,
                        visibleTransitions
                    )
                    if (Constants.DEBUG_SIMULATION) {
                        activeGraph.printRoutingDebug(
                            sources = graphSources,
                            sinks = sink,
                            transitions = visibleTransitions
                        )
                    }

                    val sinksByColor = sink.groupBy { it.getColor() }
                    val sourcePairs = levelSources.zip(graphSources)
                    val sourcePathsByColor: Map<Source, Map<String, List<Point>>> =
                        sourcePairs.associate { (levelSource, graphSource) ->
                            val pathsByColor = levelSource.getVehicleSpawnQueue()
                                .map { it.getColor() }
                                .distinct()
                                .associateWith { color ->
                                    activeGraph.getBestPath(
                                        source = graphSource,
                                        sinks = sinksByColor[color].orEmpty(),
                                        transitions = visibleTransitions
                                    )
                                }
                            levelSource to pathsByColor
                        }

                    // Sink is not reachable though it exists in the graph
                    if (sourcePathsByColor.values.any { pathsByColor -> pathsByColor.values.any { path -> path.isEmpty() } }) {
                        simulationStartNotice(true)
                        // Sink is reachable > start simulation
                    } else {
                        simulationStartInProgress = true
                        launch {
                            try {
                                if (Constants.onlinePlay) {
                                    val serverConnection = ServerConnectionService.activeOnlineClient()
                                    if (serverConnection == null) {
                                        if (Constants.DEBUG_SIMULATION) println("Server connection has not been initialized or is not active.")
                                        return@launch
                                    }

                                    val fieldId = serverConnection.getConnectedFieldId()
                                    if (fieldId.isNullOrBlank()) {
                                        if (Constants.DEBUG_SIMULATION) println("Server connection does not have an assigned field.")
                                        return@launch
                                    }

                                    if (Constants.DEBUG_SIMULATION) println("Registered server field $fieldId")
                                }

                                // Retracts the extension until the Simulation is finished
                                extensionContainer?.visible = false
                                extensionContainer?.mouseEnabled = false
                                setExtensionToggleSymbol(expanded = false)

                                simulationRunning = true
                                SourceConfigService.block()
                                Colorization.simulationRoadColorsActive = true
                                roadNetworkLayer.removeChildren()
                                roadNetworkLayer.image(
                                    drawGraphToBitmap(
                                        activeGraph,
                                        UI.WINDOW_WIDTH,
                                        UI.WINDOW_HEIGHT,
                                        transform
                                    )
                                )
                                simulationResultText.visible = false
                                simulationStartNotice(false)
                                drawContainers.forEach { drawContainer ->
                                    drawContainer.configWindows.forEach { configWindow ->
                                        configWindow.visible = false
                                    }
                                }

                                // simulate vehicle on the simulation layer
                                fun pathWeight(path: List<Point>): Double {
                                    return path.zipWithNext().sumOf { (a, b) ->
                                        activeGraph.getEdges()
                                            .first { it.getStartPoint() === a && it.getEndPoint() === b }
                                            .getWeight()
                                    }
                                }
                                sourcePathsByColor.values.flatMap { it.values }.forEach { path ->
                                    if (Constants.DEBUG_SIMULATION) {
                                        println("path weight: ${pathWeight(path)}")
                                    }
                                }

                                val graphSourcesByLevelSource = levelSources.zip(graphSources).toMap()

                                simulationController?.stopSimulation()
                                simulationController = SimulationController(
                                    level = level,
                                    simulationLayer = simulationLayer,
                                    transform = transform,
                                    visualGraph = activeGraph,
                                    sourcePathsByColor = sourcePathsByColor,
                                    graphSourcesByLevelSource = graphSourcesByLevelSource,
                                    graphSinks = sink,
                                    pixelsPerMeter = Constants.ROAD_VIEW_SIMULATION_PIXELS_PER_METER,
                                    vehicleBitmaps = vehicleBitmaps,

                                    onSimulationFinished = { result ->
                                        simulationRunning = false
                                        SourceConfigService.unblock()

                                        this@RoadViewScene.launch {
                                            sceneContainer.changeTo {
                                                ResultScene(
                                                    result = result,
                                                    roadGraph = activeGraph,
                                                    roadLevel = this@RoadViewScene.level
                                                )
                                            }
                                        }
                                    }
                                )
                                simulationController.startSimulation()
                            } catch (cause: Throwable) {
                                if (Constants.DEBUG_SIMULATION) println("Failed to start simulation: ${cause.message}")
                                simulationRunning = false
                                SourceConfigService.unblock()
                                extensionContainer?.visible = true
                                extensionContainer?.mouseEnabled = true
                                setExtensionToggleSymbol(expanded = true)
                                simulationResultText.visible = false
                            } finally {
                                simulationStartInProgress = false
                            }
                        }
                    }
                }

                // Button logic
                uiButton {
                    size = parent?.size!!
                    if (UI.HIDE_BUTTONS) {
                        this.alpha = 0.0
                    }
                }.clickedByMouseOrProjection(::startSimulationAction)
            }


            // Button to go to the level overview
            uiContainer {
                size = roadViewButtonSize
                position(buttonX(2), UI.Y_POS)

                // Button visuals
                renderButton(
                    width = roadViewButtonWidth,
                    textProvider = { Strings.backToOverview },
                    alphaVal = if (currentColorMode == ColorMode.DARK) 1.0 else UI.BUTTON_ALPHA
                )
                // Button logic
                val backToOverviewAction = {
                    launch {
                        sceneContainer.changeTo { LevelOverviewScene(Constants.playableLevels.loadLevels(), true) }
                    }
                }

                uiButton {
                    size = parent?.size!!
                    if (UI.HIDE_BUTTONS) {
                        this.alpha = 0.0
                    }
                }.clickedByMouseOrProjection(backToOverviewAction)
            }

            // Button to save the current gamestate and switch to the save notice
            uiContainer {
                size = roadViewButtonSize
                position(buttonX(3), UI.Y_POS)

                // Button visuals
                renderButton(
                    width = roadViewButtonWidth,
                    textProvider = { Strings.save },
                    alphaVal = if (currentColorMode == ColorMode.DARK) 1.0 else UI.BUTTON_ALPHA
                )
                // Button logic
                val saveLevelAction = {
                    launch {
                        Constants.savedLevels.saveLevel(level)
                        sceneContainer.changeTo { LevelSavedNotificationScene() }
                    }
                }

                uiButton {
                    size = parent?.size!!
                    if (UI.HIDE_BUTTONS) {
                        this.alpha = 0.0
                    }
                }.clickedByMouseOrProjection(saveLevelAction)
            }

            // Button to open an options and accessibility menu
            uiContainer {
                scale = UI.SCALE
                val cogDist = Constants.ROAD_VIEW_SETTINGS_ICON_INSET
                size = Size(extenderWidth, extenderWidth)
                position(UI.WINDOW_WIDTH - xDist - extenderWidth, UI.Y_POS - UI.BUTTON_HEIGHT - extenderWidth)

                // Button visual
                renderButton(
                    extenderWidth,
                    extenderWidth,
                    alphaVal = if (currentColorMode == ColorMode.DARK) 1.0 else UI.BUTTON_ALPHA,
                    interactable = false
                )

                //val cogPath = if(currentColorMode == ColorMode.DARK) "images/settings_cog_black.png" else "images/settings_cog_white.png"
                val cogPng = resourcesVfs["images/settings_cog_white.png"].readBitmap()
                image(cogPng) {
                    size = Size(extenderWidth - cogDist, extenderWidth - cogDist)
                    position(cogDist / 2, cogDist / 2)
                }

                // Button logic
                val openSettingsAction = {
                    launch {
                        val lvl = level     // Don't ask me why this is necessary. It just is.
                        sceneContainer.changeTo { SettingsScene(activeGraph, lvl) }
                    }
                }

                uiButton {
                    size = parent!!.size
                    if (UI.HIDE_BUTTONS) {
                        this.alpha = 0.0
                    }
                }.clickedByMouseOrProjection(openSettingsAction)
            }
        }


        // Button and logic for extending and retracting the additional buttons above
        uiContainer {
            this.scale = UI.SCALE
            this.mouseEnabled = true
            size = Size(extenderWidth, UI.BUTTON_HEIGHT)
            position(UI.WINDOW_WIDTH - (xDist + extenderWidth), UI.Y_POS)

            // Button visuals
            renderButton(
                extenderWidth,
                alphaVal = if (currentColorMode == ColorMode.DARK) 1.0 else UI.BUTTON_ALPHA,
                interactable = false
            )

            if (shouldRenderProjectionInteractSquare()) {
                // Interact Square
                uiContainer {
                    val squareLen = UI.BUTTON_HEIGHT - SQUARE_OFFSET
                    x = extenderWidth / 2 - squareLen / 2
                    y = SQUARE_OFFSET / 2.0

                    roundRect(
                        Size(squareLen, squareLen),
                        RectCorners(8),
                        Colorization.buttonSquareOuter
                    )
                    roundRect(
                        Size(squareLen - DARK_MODE_BUTTON_BORDER, squareLen - DARK_MODE_BUTTON_BORDER),
                        RectCorners(6),
                        Colorization.buttonSquareInner
                    )
                    {
                        x = DARK_MODE_BUTTON_BORDER / 2.0
                        y = DARK_MODE_BUTTON_BORDER / 2.0
                    }
                }
            }

            if (Constants.PROJECTION_INPUT_MODE == ProjectionInputMode.FINGER_TOUCH) {
                extensionToggleSymbol = text("+", 40, Colorization.buttonText, alignment = TextAlignment.MIDDLE_CENTER) {
                    x = extenderWidth / 2.0
                    y = UI.BUTTON_HEIGHT / 2.0 + 5
                }
            }

            // Button logic
            val toggleExtensionAction = {
                if (simulationRunning) {
                    Unit
                } else if (extension.visible) {
                    extension.visible = false
                    extension.mouseEnabled = false
                    setExtensionToggleSymbol(expanded = false)
                } else {
                    if (roadDetectionRunning) {
                        roadDetectionController.stop()
                        roadDetectionRunning = false
                        roadDetectionOverlay?.visible = false
                        showRoadDetectionStatus(null)
                    }
                    extension.visible = true
                    extension.mouseEnabled = true
                    setExtensionToggleSymbol(expanded = true)
                }
            }

            uiButton {
                size = parent?.size!!
                if (UI.HIDE_BUTTONS) {
                    this.alpha = 0.0
                }
            }.clickedByMouseOrProjection(toggleExtensionAction)
        }


        // Non-modal warning box shown top-left when simulation cannot be started
        warningOverlay = uiContainer {
            visible = false
            mouseEnabled = false

            val padding = 10.0

            warningBgRect = roundRect(Size(300.0, 100.0), RectCorners(10), Colorization.popUpBackground) {
                position(padding, padding)
                alpha = Colorization.popUpBackgroundAlpha
            }

            warningErrorText = localizedText(
                { formatWarningText(warningEntries) },
                UI.BUTTON_TEXT_SIZE - 2,
                Colorization.warning,
                alignment = TextAlignment.TOP_LEFT
            ) {
                position(padding * 2, padding * 2)
            }
        }
        installConnectionLossOverlay(
            launchAction = { action -> launch { action() } },
            onConnectionLossVisible = {
                if (roadDetectionRunning) {
                    roadDetectionController.stop()
                    roadDetectionRunning = false
                    roadDetectionOverlay?.visible = false
                    showRoadDetectionStatus(null)
                }
                if (simulationRunning || simulationStartInProgress) {
                    simulationController?.stopSimulation(showResultScreen = false)
                    simulationRunning = false
                    simulationStartInProgress = false
                    SourceConfigService.unblock()
                    Colorization.simulationRoadColorsActive = false
                    roadNetworkLayer.removeChildren()
                    roadNetworkLayer.image(drawGraphToBitmap(activeGraph, UI.WINDOW_WIDTH, UI.WINDOW_HEIGHT, transform))
                    extension.visible = true
                    extension.mouseEnabled = true
                    setExtensionToggleSymbol(expanded = true)
                }
            },
            onNewConnectionReady = {
                sceneContainer.changeTo { LevelOverviewScene(Constants.playableLevels.loadLevels(), true) }
            }
        )
    }

    private fun clearTransitionAddedListener() {
        transitionListenerClient?.setTransitionAddedListener(null)
        transitionListenerClient = null
    }
}


private enum class RoadViewWarning {
    UNCONNECTED_SOURCE,
    UNCONNECTED_SINK,
    OPEN_ROAD,
    INVALID_SOURCE_POSITION,
    INVALID_SINK_POSITION,
    INVALID_TRANSITION_CONNECTION
}

private fun Graph.hasUnattachedTransition(transitions: List<Transition>): Boolean {
    return transitions.any { transition ->
        transition.getGraph() !== this ||
            getEdges().none { edge ->
                edge.getStartPoint() === transition || edge.getEndPoint() === transition
            }
    }
}

private fun RoadViewWarning.localizedLabel(): String {
    return when (this) {
        RoadViewWarning.UNCONNECTED_SOURCE -> Strings.roadViewUnconnectedSource
        RoadViewWarning.UNCONNECTED_SINK -> Strings.roadViewUnconnectedSink
        RoadViewWarning.OPEN_ROAD -> Strings.roadViewOpenRoad
        RoadViewWarning.INVALID_SOURCE_POSITION -> Strings.roadViewInvalidSourcePosition
        RoadViewWarning.INVALID_SINK_POSITION -> Strings.roadViewInvalidSinkPosition
        RoadViewWarning.INVALID_TRANSITION_CONNECTION -> Strings.roadViewInvalidTransitionConnection
    }
}
