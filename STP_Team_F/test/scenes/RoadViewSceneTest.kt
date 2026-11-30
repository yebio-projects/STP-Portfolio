package scenes

import junit.framework.TestCase.assertEquals
import korlibs.korge.scene.SceneContainer
import korlibs.korge.scene.sceneContainer
import korlibs.korge.tests.ViewsForTesting
import korlibs.korge.time.delay
import korlibs.korge.ui.UIButton
import korlibs.korge.view.Container
import korlibs.korge.view.Text
import korlibs.korge.view.descendantsOfType
import korlibs.time.milliseconds
import model.Edge
import model.Graph
import model.Level
import model.Point
import model.Sink
import model.Source
import model.Transition
import service.LevelJsonStore
import service.renderer.VehicleBitmapCache
import service.renderer.startLevel
import service.server.ConnectionLossEvent
import service.server.ServerConnectionClient
import service.server.ServerConnectionService
import utils.AppLanguage
import utils.Colorization
import utils.Constants
import utils.Strings
import utils.UI
import java.awt.Image
import java.io.File
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.test.fail

class RoadViewSceneTest : ViewsForTesting() {

    private enum class RoadType {
        EMPTY,
        DISCONNECTED
    }

    /**
     * Creates endpoints with valid screen-edge coordinates.
     *
     * EMPTY:
     *     No road exists.
     *
     * DISCONNECTED:
     *     A road exists in the center, but it is not connected to
     *     the source or sink. This is useful for warning tests.
     */
    private fun createRoadViewTestData(
        roadType: RoadType = RoadType.EMPTY
    ): Pair<Graph, Level> {
        val graph = Graph()

        val screenMiddleY =
            UI.WINDOW_HEIGHT * UI.SCALE / 2.0

        val source = Source(
            x = 0.0,
            y = 25.0,
            elevation = 0,
            graph = graph,
            direction = 0.0,
            spawnCount = 0,
            vehicleSpawnQueue = mutableListOf(),
            screenX = 0.0,
            screenY = screenMiddleY
        )

        val sink = Sink(
            x = 90.0,
            y = 25.0,
            elevation = 0,
            color = "red",
            receivedCount = 0,
            graph = graph,
            screenX = UI.WINDOW_WIDTH * UI.SCALE,
            screenY = screenMiddleY
        )

        if (roadType == RoadType.DISCONNECTED) {
            val firstPoint = Point(
                x = 35.0,
                y = 20.0,
                elevation = 0,
                graph = graph
            )

            val secondPoint = Point(
                x = 55.0,
                y = 20.0,
                elevation = 0,
                graph = graph
            )

            graph.addEdge(
                Edge(
                    startPoint = firstPoint,
                    endPoint = secondPoint,
                    weight = firstPoint.distanceTo(secondPoint),
                    graph = graph
                )
            )
        }

        val level = Level(
            1,
            "RoadView Test Level",
            listOf(sink),
            source
        )

        return graph to level
    }

    private fun createSameDirectionTransitionTestData(): Pair<Graph, Level> {
        val (graph, level) = createRoadViewTestData(RoadType.DISCONNECTED)
        val leftTransition = Transition(
            x = 30.0,
            y = 25.0,
            graph = graph,
            isSending = true,
            fromField = "field-a",
            toField = "field-b",
            nodeId = "left"
        )
        val rightTransition = Transition(
            x = 60.0,
            y = 25.0,
            graph = graph,
            isSending = true,
            fromField = "field-a",
            toField = "field-c",
            nodeId = "right"
        )
        graph.addEdge(Edge(leftTransition, rightTransition, 30.0, graph))
        level.addTransition(leftTransition)
        level.addTransition(rightTransition)
        return graph to level
    }

    /**
     * Finds the clickable UIButton belonging to a rendered button label.
     */
    private fun Container.findButtonWithText(
        text: String
    ): UIButton? {
        for (label in descendantsOfType<Text>()) {
            if (label.text != text) {
                continue
            }

            val button = label.parent
                ?.descendantsOfType<UIButton>()
                ?.firstOrNull()
                ?: label.parent
                    ?.parent
                    ?.descendantsOfType<UIButton>()
                    ?.firstOrNull()

            if (button != null) {
                return button
            }
        }

        return null
    }

    private suspend fun waitForButton(
        text: String,
        frames: Int = 900
    ): UIButton {
        repeat(frames) {
            views.stage.findButtonWithText(text)?.let {
                return it
            }

            views.stage.delay(16.milliseconds)
        }

        val texts = views.stage
            .descendantsOfType<Text>()
            .map { it.text }
            .filter { it.isNotBlank() }
            .distinct()

        fail(
            "Button '$text' was not found. Actual texts: $texts"
        )
    }

    private suspend inline fun <reified T> waitForScene(
        container: SceneContainer,
        frames: Int = 900
    ): T {
        repeat(frames) {
            val scene = container.currentScene as? T

            if (scene != null) {
                return scene
            }

            views.stage.delay(16.milliseconds)
        }

        fail(
            "Scene ${T::class.simpleName} was not reached. " +
                "Current scene: ${container.currentScene}"
        )
    }

    private suspend fun waitForText(
        text: String,
        frames: Int = 900
    ): Text {
        repeat(frames) {
            views.stage
                .descendantsOfType<Text>()
                .firstOrNull { it.text == text }
                ?.let { return it }

            views.stage.delay(16.milliseconds)
        }

        val texts = views.stage
            .descendantsOfType<Text>()
            .map { it.text }
            .filter { it.isNotBlank() }
            .distinct()

        fail(
            "Text '$text' was not found. Actual texts: $texts"
        )
    }

    private suspend fun waitForAnyWarningText(
        frames: Int = 900
    ): Text {
        val possibleWarnings = setOf(
            Strings.roadViewUnconnectedSource,
            Strings.roadViewUnconnectedSink,
            Strings.roadViewOpenRoad,
            Strings.roadViewInvalidSourcePosition,
            Strings.roadViewInvalidSinkPosition,
            Strings.roadViewInvalidTransitionConnection
        )

        repeat(frames) {
            val warning = views.stage
                .descendantsOfType<Text>()
                .firstOrNull { text ->
                    text.visible &&
                        possibleWarnings.any { warningText ->
                            text.text.contains(warningText)
                        }
                }

            if (warning != null) {
                return warning
            }

            views.stage.delay(16.milliseconds)
        }

        val texts = views.stage
            .descendantsOfType<Text>()
            .map { it.text }
            .filter { it.isNotBlank() }
            .distinct()

        fail(
            "No road warning was displayed. Actual texts: $texts"
        )
    }

    /**
     * RoadViewScene waits for all vehicle images before creating the UI.
     * Loading them here prevents the scene test from timing out while
     * waiting for the first button.
     */
    private suspend fun openRoadView(
        container: SceneContainer,
        graph: Graph?,
        level: Level
    ): RoadViewScene {
        VehicleBitmapCache.load()

        container.changeTo {
            RoadViewScene(
                graph = graph,
                level = level
            )
        }

        val scene =
            waitForScene<RoadViewScene>(container)

        val simulationButton =
            waitForButton(Strings.startSimulation)

        val extensionContainer =
            findExtensionContainer(simulationButton)

        waitUntil(
            "RoadViewScene did not finish building its controls."
        ) {
            val sceneButtonCount =
                container.currentScene
                    ?.sceneView
                    ?.descendantsOfType<UIButton>()
                    ?.size
                    ?: 0

            extensionContainer
                .descendantsOfType<UIButton>()
                .size >= 5 &&
                sceneButtonCount >= 6
        }

        views.stage.delay(32.milliseconds)

        return scene
    }

    private fun cleanupRoadViewGlobals() {
        ServerConnectionService.clearConnectionLoss()
        Colorization.simulationRoadColorsActive = false
    }

    private suspend fun waitUntil(
        message: String,
        frames: Int = 900,
        predicate: () -> Boolean
    ) {
        repeat(frames) {
            if (predicate()) {
                return
            }

            views.stage.delay(16.milliseconds)
        }

        fail(message)
    }

    private fun findExtensionContainer(
        simulationButton: UIButton
    ): Container {
        val simulationControl =
            simulationButton.parent as? Container
                ?: fail(
                    "The simulation button has no parent container."
                )

        return simulationControl.parent as? Container
            ?: fail(
                "The RoadView extension container was not found."
            )
    }

    private fun ServerConnectionClient.setPrivateField(
        name: String,
        value: Any?
    ) {
        javaClass.getDeclaredField(name).apply {
            isAccessible = true
            set(this@setPrivateField, value)
        }
    }

    private suspend fun waitForExtensionToggleButton(
        container: SceneContainer,
        extensionContainer: Container,
        frames: Int = 900
    ): UIButton {
        val extensionButtons =
            extensionContainer
                .descendantsOfType<UIButton>()
                .toSet()

        val expectedX =
            UI.WINDOW_WIDTH -
                (
                    Constants.ROAD_VIEW_EDGE_DISTANCE +
                        Constants.ROAD_VIEW_EXTENDER_WIDTH
                    )

        repeat(frames) {
            val toggleButton =
                container.currentScene
                    ?.sceneView
                    ?.descendantsOfType<UIButton>()
                    ?.firstOrNull { button ->
                        val buttonContainer =
                            button.parent as? Container
                                ?: return@firstOrNull false

                        button !in extensionButtons &&
                            abs(
                                buttonContainer.width -
                                    Constants.ROAD_VIEW_EXTENDER_WIDTH
                            ) < 0.01 &&
                            abs(
                                buttonContainer.height -
                                    UI.BUTTON_HEIGHT
                            ) < 0.01 &&
                            abs(
                                buttonContainer.x -
                                    expectedX
                            ) < 0.01 &&
                            abs(
                                buttonContainer.y -
                                    UI.Y_POS
                            ) < 0.01
                    }

            if (toggleButton != null) {
                return toggleButton
            }

            views.stage.delay(16.milliseconds)
        }

        fail("The RoadView extension toggle button was not found.")
    }

    private fun findSettingsButton(
        extensionContainer: Container
    ): UIButton {
        val settingsContainer =
            extensionContainer.children
                .lastOrNull() as? Container
                ?: fail(
                    "The settings control container was not found."
                )

        return settingsContainer
            .descendantsOfType<UIButton>()
            .singleOrNull()
            ?: fail(
                "Expected exactly one UIButton inside " +
                    "the settings control container."
            )
    }

    @Test
    fun displaysMainRoadViewControls() = viewsTest {
        val previousOnlinePlay = Constants.onlinePlay
        val previousClient = ServerConnectionService.client
        val previousLanguage = Strings.currentLanguage

        try {
            Constants.onlinePlay = false
            ServerConnectionService.client = null
            Strings.currentLanguage = AppLanguage.GERMAN
            ServerConnectionService.clearConnectionLoss()

            val (graph, level) = createRoadViewTestData()
            val container = sceneContainer()

            openRoadView(
                container = container,
                graph = graph,
                level = level
            )

            assertNotNull(
                waitForButton(Strings.startCameraDetection)
            )

            assertNotNull(
                waitForButton(Strings.startSimulation)
            )

            assertNotNull(
                waitForButton(Strings.backToOverview)
            )

            assertNotNull(
                waitForButton(Strings.save)
            )
        } finally {
            cleanupRoadViewGlobals()
            Constants.onlinePlay = previousOnlinePlay
            ServerConnectionService.client = previousClient
            Strings.currentLanguage = previousLanguage
        }
    }

    @Test
    fun unreachableEndpointsNoticeStartsHidden() = viewsTest {
        val previousOnlinePlay = Constants.onlinePlay
        val previousClient = ServerConnectionService.client
        val previousLanguage = Strings.currentLanguage

        try {
            Constants.onlinePlay = false
            ServerConnectionService.client = null
            Strings.currentLanguage = AppLanguage.GERMAN
            ServerConnectionService.clearConnectionLoss()

            val (graph, level) = createRoadViewTestData()
            val container = sceneContainer()

            openRoadView(
                container = container,
                graph = graph,
                level = level
            )

            val notice = waitForText(
                Strings.unreachableEndpoints
            )

            assertFalse(
                notice.visible,
                "The unreachable-endpoints notice should start hidden."
            )
        } finally {
            cleanupRoadViewGlobals()
            Constants.onlinePlay = previousOnlinePlay
            ServerConnectionService.client = previousClient
            Strings.currentLanguage = previousLanguage
        }
    }

    @Test
    fun opensWithNullGraphAndUsesFallbackGraph() = viewsTest {
        val previousOnlinePlay = Constants.onlinePlay
        val previousClient = ServerConnectionService.client

        try {
            Constants.onlinePlay = false
            ServerConnectionService.client = null
            ServerConnectionService.clearConnectionLoss()

            val (_, level) = createRoadViewTestData()
            val container = sceneContainer()

            val scene = openRoadView(
                container = container,
                graph = null,
                level = level
            )

            assertSame(
                scene,
                container.currentScene
            )

            assertNotNull(
                waitForButton(Strings.startSimulation)
            )
        } finally {
            cleanupRoadViewGlobals()
            Constants.onlinePlay = previousOnlinePlay
            ServerConnectionService.client = previousClient
        }
    }

    @Test
    fun graphContainingRoadsIsAttachedToLevel() = viewsTest {
        val previousOnlinePlay = Constants.onlinePlay
        val previousClient = ServerConnectionService.client

        try {
            Constants.onlinePlay = false
            ServerConnectionService.client = null
            ServerConnectionService.clearConnectionLoss()

            val (graph, level) = createRoadViewTestData(
                RoadType.DISCONNECTED
            )

            val container = sceneContainer()

            openRoadView(
                container = container,
                graph = graph,
                level = level
            )

            assertSame(
                graph,
                level.getRoadNetwork().getGraph(),
                "A graph containing roads should be attached to the level."
            )
        } finally {
            cleanupRoadViewGlobals()
            Constants.onlinePlay = previousOnlinePlay
            ServerConnectionService.client = previousClient
        }
    }

    @Test
    fun onlineSceneEntryRemovesTransitionsFromOtherFields() = viewsTest {
        val previousOnlinePlay = Constants.onlinePlay
        val previousClient = ServerConnectionService.client
        var client: ServerConnectionClient? = null

        try {
            Constants.onlinePlay = true
            ServerConnectionService.clearConnectionLoss()

            val onlineClient = ServerConnectionClient(httpBaseUrl = "http://127.0.0.1:1")
            client = onlineClient
            onlineClient.setPrivateField("currentFieldId", "field-0-0")
            onlineClient.setPrivateField("connectionOpen", true)
            ServerConnectionService.client = onlineClient

            val (graph, level) = createRoadViewTestData()
            val foreignGraph = Graph()
            val foreignSource = Source(
                x = 10.0,
                y = 10.0,
                elevation = 0,
                graph = foreignGraph,
                direction = 0.0,
                spawnCount = 0,
                vehicleSpawnQueue = mutableListOf()
            )
            val foreignTransition = Transition(
                x = 90.0,
                y = 25.0,
                graph = foreignGraph,
                isSending = true,
                fromField = "field-0-1",
                toField = "field-1-1",
                nodeId = "transition-foreign",
                biDirectionalWay = true
            )
            foreignGraph.addEdge(
                Edge(
                    foreignSource,
                    foreignTransition,
                    foreignSource.distanceTo(foreignTransition),
                    foreignGraph
                )
            )
            level.addTransition(foreignTransition)

            val container = sceneContainer()
            openRoadView(
                container = container,
                graph = graph,
                level = level
            )

            waitUntil(
                "RoadViewScene did not remove transitions from other fields."
            ) {
                level.getTransitions().none { it.nodeId == "transition-foreign" }
            }
            assertFalse(
                foreignGraph.getEdges().any {
                    it.getStartPoint() === foreignTransition ||
                        it.getEndPoint() === foreignTransition
                }
            )
        } finally {
            cleanupRoadViewGlobals()
            client?.close()
            Constants.onlinePlay = previousOnlinePlay
            ServerConnectionService.client = previousClient
        }
    }

    @Test
    fun startLevelOrientsShorterSendingTransitionPathAsReachableTarget() = viewsTest {
        val graph = Graph()
        val source = Source(
            x = 0.0,
            y = 0.0,
            elevation = 0,
            graph = graph,
            direction = 0.0,
            spawnCount = 0,
            vehicleSpawnQueue = mutableListOf(),
            screenX = 0.0,
            screenY = UI.WINDOW_HEIGHT / 2.0
        )
        val sink = Sink(
            x = 60.0,
            y = 20.0,
            elevation = 0,
            color = "red",
            receivedCount = 0,
            graph = graph,
            screenX = UI.WINDOW_WIDTH.toDouble(),
            screenY = UI.WINDOW_HEIGHT / 2.0
        )
        val roadStart = Point(5.0, 0.0, 0, graph)
        val junction = Point(15.0, 0.0, 0, graph)
        val sinkRoad = Point(60.0, 20.0, 0, graph)
        val transition = Transition(
            x = 20.0,
            y = 0.0,
            graph = graph,
            isSending = true,
            fromField = "field-a",
            toField = "field-b",
            nodeId = "transition-out"
        )

        graph.addEdge(Edge(roadStart, junction, 10.0, graph))
        graph.addEdge(Edge(junction, sinkRoad, 50.0, graph))
        graph.addEdge(Edge(junction, transition, 5.0, graph))

        val level = Level(
            id = 1,
            description = "Transition startup orientation",
            sinks = listOf(sink),
            source = source
        )
        level.addTransition(transition)

        val graphVals = views.stage.startLevel(level, graph)

        val path = graphVals.graph.getBestPath(
            source = graphVals.graphSources.first(),
            sinks = graphVals.graphSinks,
            transitions = level.getTransitions()
        )

        assertSame(
            transition,
            path.last(),
            "The initial startup orientation should make the shorter sending transition path reachable."
        )
    }

    @Test
    fun simulationButtonWithEmptyGraphKeepsRoadViewOpen() =
        viewsTest {
            val previousOnlinePlay = Constants.onlinePlay
            val previousClient = ServerConnectionService.client

            try {
                Constants.onlinePlay = false
                ServerConnectionService.client = null
                ServerConnectionService.clearConnectionLoss()
                Colorization.simulationRoadColorsActive = false

                val (graph, level) = createRoadViewTestData(
                    RoadType.EMPTY
                )

                val container = sceneContainer()

                val roadView = openRoadView(
                    container = container,
                    graph = graph,
                    level = level
                )

                waitForButton(
                    Strings.startSimulation
                ).simulateClick()

                views.stage.delay(100.milliseconds)

                assertSame(
                    roadView,
                    container.currentScene,
                    "An empty graph must not start the simulation."
                )

                assertFalse(
                    Colorization.simulationRoadColorsActive
                )
            } finally {
                cleanupRoadViewGlobals()
                Constants.onlinePlay = previousOnlinePlay
                ServerConnectionService.client = previousClient
            }
        }

    @Test
    fun disconnectedRoadDisplaysWarningOverlay() = viewsTest {
        val previousOnlinePlay = Constants.onlinePlay
        val previousClient = ServerConnectionService.client

        try {
            Constants.onlinePlay = false
            ServerConnectionService.client = null
            ServerConnectionService.clearConnectionLoss()
            Colorization.simulationRoadColorsActive = false

            val (graph, level) = createRoadViewTestData(
                RoadType.DISCONNECTED
            )

            val container = sceneContainer()

            val roadView = openRoadView(
                container = container,
                graph = graph,
                level = level
            )

            views.stage.delay(100.milliseconds)

            waitForButton(
                Strings.startSimulation
            ).simulateClick()

            val warningText = waitForAnyWarningText()

            assertTrue(
                warningText.visible,
                "A road validation warning should be visible."
            )

            assertSame(
                roadView,
                container.currentScene
            )

            assertFalse(
                Colorization.simulationRoadColorsActive
            )
        } finally {
            cleanupRoadViewGlobals()
            Constants.onlinePlay = previousOnlinePlay
            ServerConnectionService.client = previousClient
        }
    }

    @Test
    fun unattachedVisibleTransitionBlocksSimulationStart() = viewsTest {
        val previousOnlinePlay = Constants.onlinePlay
        val previousClient = ServerConnectionService.client

        try {
            Constants.onlinePlay = false
            ServerConnectionService.client = null
            ServerConnectionService.clearConnectionLoss()
            Colorization.simulationRoadColorsActive = false

            val graph = Graph()
            val source = Source(
                x = 0.0,
                y = 25.0,
                elevation = 0,
                direction = 0.0,
                spawnCount = 0,
                graph = graph,
                vehicleSpawnQueue = mutableListOf(),
                screenX = 0.0,
                screenY = UI.WINDOW_HEIGHT * UI.SCALE / 2.0
            )
            val sink = Sink(
                x = 90.0,
                y = 25.0,
                elevation = 0,
                color = "red",
                receivedCount = 0,
                graph = graph,
                screenX = UI.WINDOW_WIDTH * UI.SCALE,
                screenY = UI.WINDOW_HEIGHT * UI.SCALE / 2.0
            )
            val roadStart = Point(
                x = 5.0,
                y = 25.0,
                elevation = 0,
                graph = graph
            )
            val roadEnd = Point(
                x = 85.0,
                y = 25.0,
                elevation = 0,
                graph = graph
            )
            graph.addEdge(Edge(roadStart, roadEnd, roadStart.distanceTo(roadEnd), graph))

            val transition = Transition(
                x = 90.0,
                y = 25.0,
                graph = graph,
                isSending = true,
                fromField = "field-0-0",
                toField = "field-1-0",
                nodeId = "transition-unattached",
                biDirectionalWay = true
            )
            val level = Level(1, "RoadView Test Level", listOf(sink), source)
            level.addTransition(transition)

            val container = sceneContainer()
            val roadView = openRoadView(
                container = container,
                graph = graph,
                level = level
            )

            waitForButton(Strings.startSimulation).simulateClick()

            waitUntil(
                "Unattached transition warning was not displayed."
            ) {
                views.stage
                    .descendantsOfType<Text>()
                    .any { text ->
                        text.visible &&
                            text.text.contains(Strings.roadViewInvalidTransitionConnection)
                    }
            }

            assertSame(roadView, container.currentScene)
            assertFalse(Colorization.simulationRoadColorsActive)
        } finally {
            cleanupRoadViewGlobals()
            Constants.onlinePlay = previousOnlinePlay
            ServerConnectionService.client = previousClient
        }
    }

    @Test
    fun extensionButtonShowsAndHidesControlPanel() =
        viewsTest {
            try {
                Constants.onlinePlay = false
                ServerConnectionService.client = null
                ServerConnectionService.clearConnectionLoss()

                val (graph, level) =
                    createRoadViewTestData()

                val container =
                    sceneContainer()

                val roadView =
                    openRoadView(
                        container = container,
                        graph = graph,
                        level = level
                    )

                val simulationButton =
                    waitForButton(
                        Strings.startSimulation
                    )

                val extensionContainer =
                    findExtensionContainer(
                        simulationButton
                    )

                val toggleButton =
                    waitForExtensionToggleButton(
                        container,
                        extensionContainer
                    )

                assertFalse(
                    extensionContainer.visible
                )

                toggleButton.simulateClick()

                waitUntil(
                    "Extension did not become visible."
                ) {
                    extensionContainer.visible
                }

                assertTrue(
                    extensionContainer.visible
                )

                assertSame(
                    roadView,
                    container.currentScene
                )

                Thread.sleep(200L)

                toggleButton.simulateClick()

                waitUntil(
                    "Extension did not become hidden."
                ) {
                    !extensionContainer.visible
                }

                assertFalse(
                    extensionContainer.visible
                )

                assertSame(
                    roadView,
                    container.currentScene
                )
            } finally {
                cleanupRoadViewGlobals()
                Constants.onlinePlay = false
                ServerConnectionService.client = null
                ServerConnectionService.clearConnectionLoss()
            }
        }

    @Test
    fun openingExtensionDisplaysAllControlButtons() =
        viewsTest {
            try {
                Constants.onlinePlay = false
                ServerConnectionService.client = null
                ServerConnectionService.clearConnectionLoss()

                val (graph, level) =
                    createRoadViewTestData()

                val container =
                    sceneContainer()

                openRoadView(
                    container = container,
                    graph = graph,
                    level = level
                )

                val simulationButton =
                    waitForButton(
                        Strings.startSimulation
                    )

                val extensionContainer =
                    findExtensionContainer(
                        simulationButton
                    )

                val toggleButton =
                    waitForExtensionToggleButton(
                        container,
                        extensionContainer
                    )

                toggleButton.simulateClick()

                waitUntil(
                    "Extension did not become visible."
                ) {
                    extensionContainer.visible
                }

                assertNotNull(
                    extensionContainer.findButtonWithText(
                        Strings.startCameraDetection
                    )
                )

                assertNotNull(
                    extensionContainer.findButtonWithText(
                        Strings.startSimulation
                    )
                )

                assertNotNull(
                    extensionContainer.findButtonWithText(
                        Strings.backToOverview
                    )
                )

                assertNotNull(
                    extensionContainer.findButtonWithText(
                        Strings.save
                    )
                )

                assertTrue(
                    extensionContainer
                        .descendantsOfType<UIButton>()
                        .size >= 5
                )
            } finally {
                cleanupRoadViewGlobals()
                Constants.onlinePlay = false
                ServerConnectionService.client = null
                ServerConnectionService.clearConnectionLoss()
            }
        }

    @Test
    fun settingsButtonOpensSettingsScene() =
        viewsTest {
            try {
                Constants.onlinePlay = false
                ServerConnectionService.client = null
                ServerConnectionService.clearConnectionLoss()

                val (graph, level) =
                    createRoadViewTestData()

                val container =
                    sceneContainer()

                openRoadView(
                    container = container,
                    graph = graph,
                    level = level
                )

                val simulationButton =
                    waitForButton(
                        Strings.startSimulation
                    )

                val extensionContainer =
                    findExtensionContainer(
                        simulationButton
                    )

                extensionContainer.visible = true
                extensionContainer.mouseEnabled = true

                val settingsButton =
                    waitForSettingsButton(
                        extensionContainer
                    )

                settingsButton.simulateClick()

                val settingsScene =
                    waitForScene<SettingsScene>(
                        container
                    )

                assertEquals(
                    0,
                    settingsScene.currentPage
                )

                assertSame(
                    settingsScene,
                    container.currentScene
                )
            } finally {
                cleanupRoadViewGlobals()

                Constants.onlinePlay = false
                ServerConnectionService.client = null
                ServerConnectionService.clearConnectionLoss()
            }
        }

    @Test
    fun saveButtonStoresLevelAndOpensNotificationScene() =
        viewsTest {
            val previousOnlinePlay = Constants.onlinePlay
            val previousClient = ServerConnectionService.client
            val previousSavedLevels = Constants.savedLevels

            val saveFile = File(
                "build/tmp/road-view-scene-test-levels.json"
            )

            saveFile.parentFile?.mkdirs()
            saveFile.delete()

            try {
                Constants.onlinePlay = false
                ServerConnectionService.client = null
                ServerConnectionService.clearConnectionLoss()

                Constants.savedLevels =
                    LevelJsonStore(
                        saveFile.path
                    )

                val (graph, level) =
                    createRoadViewTestData()

                val container =
                    sceneContainer()

                openRoadView(
                    container = container,
                    graph = graph,
                    level = level
                )

                val simulationButton =
                    waitForButton(
                        Strings.startSimulation
                    )

                val extensionContainer =
                    findExtensionContainer(
                        simulationButton
                    )

                extensionContainer.visible = true
                extensionContainer.mouseEnabled = true

                val saveButton =
                    extensionContainer.findButtonWithText(
                        Strings.save
                    ) ?: fail(
                        "Save button was not found inside extension container."
                    )

                saveButton.simulateClick()

                waitForScene<LevelSavedNotificationScene>(
                    container
                )

                val savedLevels =
                    Constants.savedLevels.loadLevels()

                assertTrue(
                    savedLevels.any {
                        it.getId() == level.getId()
                    },
                    "The level should have been written to the test store."
                )
            } finally {
                cleanupRoadViewGlobals()
                Constants.savedLevels = previousSavedLevels
                Constants.onlinePlay = previousOnlinePlay
                ServerConnectionService.client = previousClient
                saveFile.delete()
            }
        }

    @Test
    fun backButtonReturnsToLevelOverview() = viewsTest {
        val previousOnlinePlay = Constants.onlinePlay
        val previousClient = ServerConnectionService.client

        try {
            Constants.onlinePlay = false
            ServerConnectionService.client = null
            ServerConnectionService.clearConnectionLoss()

            val (graph, level) = createRoadViewTestData()
            val container = sceneContainer()

            openRoadView(
                container = container,
                graph = graph,
                level = level
            )

            waitForButton(
                Strings.backToOverview
            ).simulateClick()

            waitForScene<LevelOverviewScene>(
                container
            )
        } finally {
            cleanupRoadViewGlobals()
            Constants.onlinePlay = previousOnlinePlay
            ServerConnectionService.client = previousClient
        }
    }

    @Test
    fun connectionLossOverlayAppearsInsideRoadView() = viewsTest {
        val previousOnlinePlay = Constants.onlinePlay
        val previousClient = ServerConnectionService.client
        val previousEvent =
            ServerConnectionService.connectionLossEvent
        val previousDialogOpen =
            ServerConnectionService.connectionLossDialogOpen

        try {
            Constants.onlinePlay = true
            ServerConnectionService.client = null
            ServerConnectionService.connectionLossEvent = null
            ServerConnectionService.connectionLossDialogOpen = false

            val (graph, level) = createRoadViewTestData()
            val container = sceneContainer()

            openRoadView(
                container = container,
                graph = graph,
                level = level
            )

            ServerConnectionService.connectionLossEvent =
                ConnectionLossEvent(
                    previousWorldId = "world-test",
                    previousFieldId = "field-test"
                )

            ServerConnectionService.connectionLossDialogOpen = false

            val title = waitForText(
                Strings.serverConnectionLostTitle
            )

            assertTrue(title.visible)

            assertTrue(
                ServerConnectionService.connectionLossDialogOpen
            )
        } finally {
            cleanupRoadViewGlobals()

            ServerConnectionService.connectionLossEvent =
                previousEvent

            ServerConnectionService.connectionLossDialogOpen =
                previousDialogOpen

            Constants.onlinePlay = previousOnlinePlay
            ServerConnectionService.client = previousClient
        }
    }

    @Test
    fun lifecycleMethodsStopRoadDetectionWithoutError() =
        viewsTest {
            val (graph, level) = createRoadViewTestData()

            val scene = RoadViewScene(
                graph = graph,
                level = level
            )

            scene.sceneBeforeLeaving()
            scene.sceneAfterDestroy()

            assertTrue(true)
        }

    @Test
    fun connectedSameDirectionTransitionsDisplaysWarning() = viewsTest {
        val previousOnlinePlay = Constants.onlinePlay
        val previousClient = ServerConnectionService.client

        try {
            Constants.onlinePlay = false
            ServerConnectionService.client = null
            ServerConnectionService.clearConnectionLoss()
            Colorization.simulationRoadColorsActive = false

            val (graph, level) = createSameDirectionTransitionTestData()

            val container = sceneContainer()

            val roadView = openRoadView(container = container, graph = graph, level = level)

            views.stage.delay(100.milliseconds)

            waitForButton(Strings.startSimulation).simulateClick()

            val warningText = waitForAnyWarningText()

            assertTrue(
                warningText.visible,
                "The road validation warning overlay should be visible."
            )

            assertTrue(
                warningText.text.contains(Strings.roadViewInvalidTransitionConnection),
                "The invalid transition connection warning must appear in the overlay text."
            )

            assertSame(roadView, container.currentScene)
            assertFalse(Colorization.simulationRoadColorsActive)
        } finally {
            cleanupRoadViewGlobals()
            Constants.onlinePlay = previousOnlinePlay
            ServerConnectionService.client = previousClient
        }
    }

    private suspend fun waitForSettingsButton(
        extensionContainer: Container,
        frames: Int = 900
    ): UIButton {
        repeat(frames) {
            val settingsContainer =
                extensionContainer.children
                    .filterIsInstance<Container>()
                    .lastOrNull()

            val button =
                settingsContainer
                    ?.descendantsOfType<UIButton>()
                    ?.singleOrNull()

            if (button != null) {
                return button
            }

            views.stage.delay(16.milliseconds)
        }

        fail(
            "The settings button was not found. " +
                "Extension children: ${extensionContainer.children.size}"
        )
    }
}
