package controller

import korlibs.korge.tests.ViewsForTesting
import korlibs.korge.time.delay
import korlibs.korge.view.Container
import korlibs.korge.view.container
import korlibs.time.milliseconds
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import model.Edge
import model.Graph
import model.Level
import model.Point
import model.SimpleSimulationResult
import model.Sink
import model.Source
import model.Transition
import model.Vehicle
import model.VehicleType
import service.SimulationController
import service.renderer.createGraphScreenTransform
import service.server.ServerConnectionService
import service.server.WebSocketMessage
import utils.Constants
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class SimulationControllerTest2 :
    ViewsForTesting() {

    private data class ControllerFixture(
        val controller: SimulationController,
        val layer: Container,
        val level: Level,
        val graph: Graph
    )

    private data class RemoteFixture(
        val controller: SimulationController,
        val layer: Container,
        val level: Level,
        val graph: Graph,
        val transition: Transition
    )

    private suspend fun withStableSimulationGlobals(
        block: suspend () -> Unit
    ) {
        val previousSpeed =
            Constants.SIMULATION_SPEED

        val previousOnlinePlay =
            Constants.onlinePlay

        val previousClient =
            ServerConnectionService.client

        try {
            Constants.SIMULATION_SPEED = 1
            Constants.onlinePlay = false
            ServerConnectionService.client = null

            block()
        } finally {
            ServerConnectionService.client =
                previousClient

            Constants.onlinePlay =
                previousOnlinePlay

            Constants.SIMULATION_SPEED =
                previousSpeed
        }
    }

    private fun vehicleType(
        name: String = "Car",
        color: String = "red",
        maximumSpeed: Double = 40.0,
        acceleration: Double = 10.0,
        spawnSpeed: Double = 0.0,
        frequency: Double = 1.0
    ): VehicleType {
        return VehicleType(
            name,
            when (name) {
                "Truck" -> 8.0
                "Motorcycle" -> 2.0
                else -> 4.0
            },
            color,
            maximumSpeed,
            acceleration,
            spawnSpeed,
            frequency
        )
    }

    private fun createBasicControllerFixture(
        onFinished: (SimpleSimulationResult) -> Unit = {}
    ): ControllerFixture {
        val graph = Graph()

        val first = Point(
            0.0,
            0.0,
            0,
            graph
        )

        val second = Point(
            100.0,
            0.0,
            0,
            graph
        )

        graph.addEdge(
            Edge(
                first,
                second,
                100.0,
                graph
            )
        )

        val source = Source(
            0.0,
            0.0,
            0,
            graph,
            0.0,
            0,
            mutableListOf(),
            0.0
        )

        val sink = Sink(
            100.0,
            0.0,
            0,
            "red",
            0,
            graph
        )

        val level = Level(
            1,
            "Additional coverage fixture",
            listOf(sink),
            source
        )

        val layer = views.stage.container()

        val controller = SimulationController(
            level = level,
            simulationLayer = layer,
            visualGraph = graph,
            pathPoints = listOf(first, second),
            onSimulationFinished = onFinished,
            transform = createGraphScreenTransform(
                graph,
                800,
                600
            )
        )

        return ControllerFixture(
            controller = controller,
            layer = layer,
            level = level,
            graph = graph
        )
    }

    private fun createRemoteFixture(
        sinkColors: List<String> = listOf("red"),
        includeRoute: Boolean = true
    ): RemoteFixture {
        val graph = Graph()

        val source = Source(
            -100.0,
            0.0,
            0,
            graph,
            0.0,
            0,
            mutableListOf(),
            0.0
        )

        val sinks = sinkColors.mapIndexed {
                index,
                color ->
            Sink(
                100.0,
                index.toDouble(),
                0,
                color,
                0,
                graph
            )
        }

        val level = Level(
            1,
            "Remote vehicle fixture",
            sinks,
            source
        )

        val receivingTransition = Transition(
            x = 0.0,
            y = 0.0,
            graph = graph,
            isSending = false,
            fromField = "field-b",
            toField = "field-a",
            nodeId = "transition-in"
        )

        level.addTransition(
            receivingTransition
        )

        val roadStart = Point(
            1.0,
            0.0,
            0,
            graph
        )

        val roadEnd = Point(
            90.0,
            0.0,
            0,
            graph
        )

        graph.addPoint(receivingTransition)
        graph.addPoint(roadStart)
        graph.addPoint(roadEnd)

        if (includeRoute) {
            graph.addEdge(
                Edge(
                    receivingTransition,
                    roadStart,
                    1.0,
                    graph
                )
            )

            graph.addEdge(
                Edge(
                    roadStart,
                    roadEnd,
                    89.0,
                    graph
                )
            )
        }

        val layer = views.stage.container()

        val controller = SimulationController(
            level = level,
            simulationLayer = layer,
            visualGraph = graph,
            graphSinks = sinks,
            transform = createGraphScreenTransform(
                graph,
                800,
                600
            )
        )

        return RemoteFixture(
            controller = controller,
            layer = layer,
            level = level,
            graph = graph,
            transition = receivingTransition
        )
    }

    private fun vehicleProperties(
        typeName: String,
        red: Int,
        green: Int,
        blue: Int,
        currentSpeed: Double = 12.5
    ) = buildJsonObject {
        put("type", typeName)
        put("currentSpeed", currentSpeed)

        put(
            "color",
            buildJsonObject {
                put("r", red)
                put("g", green)
                put("b", blue)
                put("a", 255)
            }
        )
    }

    private fun arrivalMessage(
        typeName: String,
        red: Int,
        green: Int,
        blue: Int,
        currentSpeed: Double = 12.5,
        transitionNodeId: String? =
            "transition-in",
        fromFieldId: String? =
            "field-b",
        toFieldId: String? =
            "field-a"
    ): WebSocketMessage {
        return WebSocketMessage(
            type = "VEHICLE_ARRIVAL",
            transitionNodeId =
                transitionNodeId,
            fromFieldId =
                fromFieldId,
            toFieldId =
                toFieldId,
            level = 0,
            vehicleProperties =
                vehicleProperties(
                    typeName,
                    red,
                    green,
                    blue,
                    currentSpeed
                )
        )
    }

    @Test
    fun congestionWarningUsesLowMediumAndHighVolumes() =
        viewsTest {
            val fixture =
                createBasicControllerFixture()

            val threshold =
                Constants.DEADLOCK_THRESHOLD_SECONDS

            assertEquals(
                0.1,
                fixture.controller
                    .congestionWarningVolumeForTimer(
                        -1.0
                    )
            )

            assertEquals(
                0.1,
                fixture.controller
                    .congestionWarningVolumeForTimer(
                        threshold / 3.0 - 0.001
                    )
            )

            assertEquals(
                0.5,
                fixture.controller
                    .congestionWarningVolumeForTimer(
                        threshold / 3.0
                    )
            )

            assertEquals(
                0.5,
                fixture.controller
                    .congestionWarningVolumeForTimer(
                        2.0 * threshold / 3.0 -
                            0.001
                    )
            )

            assertEquals(
                1.0,
                fixture.controller
                    .congestionWarningVolumeForTimer(
                        2.0 * threshold / 3.0
                    )
            )

            assertEquals(
                1.0,
                fixture.controller
                    .congestionWarningVolumeForTimer(
                        threshold * 2.0
                    )
            )
        }

    @Test
    fun colorToNameCoversAllColorBranches() =
        viewsTest {
            val controller =
                createBasicControllerFixture()
                    .controller

            assertEquals(
                "yellow",
                controller.colorToName(
                    255,
                    255,
                    0
                )
            )

            assertEquals(
                "red",
                controller.colorToName(
                    255,
                    30,
                    20
                )
            )

            assertEquals(
                "green",
                controller.colorToName(
                    10,
                    240,
                    20
                )
            )

            assertEquals(
                "blue",
                controller.colorToName(
                    10,
                    20,
                    250
                )
            )

            /*
             * Equal channels follow the red branch.
             */
            assertEquals(
                "red",
                controller.colorToName(
                    0,
                    0,
                    0
                )
            )
        }

    @Test
    fun startSimulationRejectsZeroSimulationSpeed() =
        viewsTest {
            val previousSpeed =
                Constants.SIMULATION_SPEED

            val fixture =
                createBasicControllerFixture()

            try {
                Constants.SIMULATION_SPEED = 0

                val exception =
                    assertFailsWith<
                        IllegalArgumentException
                        > {
                        fixture.controller
                            .startSimulation()
                    }

                assertTrue(
                    exception.message
                        ?.contains(
                            "greater than zero"
                        ) == true
                )
            } finally {
                Constants.SIMULATION_SPEED =
                    previousSpeed

                fixture.controller
                    .stopSimulation(
                        showResultScreen = false
                    )
            }
        }

    @Test
    fun stoppingWithResultsDisabledSuppressesCallback() =
        viewsTest {
            withStableSimulationGlobals {
                var result:
                    SimpleSimulationResult? = null

                val fixture =
                    createBasicControllerFixture {
                        result = it
                    }

                fixture.controller
                    .startSimulation()

                fixture.controller
                    .stopSimulation(
                        showResultScreen = false
                    )

                assertNull(result)
                assertTrue(
                    fixture.controller
                        .getActiveVehicles()
                        .isEmpty()
                )
                assertEquals(
                    0,
                    fixture.layer.numChildren
                )

                /*
                 * A second stop is no longer a running
                 * simulation and must not trigger a result.
                 */
                fixture.controller
                    .stopSimulation()

                assertNull(result)
            }
        }

    @Test
    fun stoppingEmptyRunningSimulationReturnsZeroResult() =
        viewsTest {
            withStableSimulationGlobals {
                var result:
                    SimpleSimulationResult? = null

                val fixture =
                    createBasicControllerFixture {
                        result = it
                    }

                fixture.controller
                    .startSimulation()

                fixture.controller
                    .stopSimulation()

                val finalResult =
                    assertNotNull(result)

                assertFalse(
                    finalResult.isCongested
                )

                assertFalse(
                    finalResult.isDeadlocked
                )

                assertEquals(
                    0,
                    finalResult.totalVehiclesSpawned
                )

                assertEquals(
                    0,
                    finalResult.arrivedVehiclesCount
                )

                assertEquals(
                    0.0,
                    finalResult.averageSpeedKmh
                )

                assertEquals(
                    0.0,
                    finalResult
                        .simulationDurationSeconds
                )
            }
        }

    @Test
    fun restartingSimulationDoesNotEmitIntermediateResult() =
        viewsTest {
            withStableSimulationGlobals {
                var callbackCount = 0

                val fixture =
                    createBasicControllerFixture {
                        callbackCount++
                    }

                fixture.controller
                    .startSimulation()

                /*
                 * startSimulation first stops an existing
                 * updater with showResultScreen=false.
                 */
                fixture.controller
                    .startSimulation()

                assertEquals(
                    0,
                    callbackCount
                )

                fixture.controller
                    .stopSimulation()

                assertEquals(
                    1,
                    callbackCount
                )
            }
        }

    @Test
    fun sourceWithoutAnyPathDoesNotSpawnVehicle() =
        viewsTest {
            withStableSimulationGlobals {
                val graph = Graph()

                graph.addPoint(
                    Point(
                        0.0,
                        0.0,
                        0,
                        graph
                    )
                )

                graph.addPoint(
                    Point(
                        100.0,
                        0.0,
                        0,
                        graph
                    )
                )

                val source = Source(
                    0.0,
                    0.0,
                    0,
                    graph,
                    0.0,
                    0,
                    mutableListOf(
                        vehicleType()
                    ),
                    0.0
                )

                val sink = Sink(
                    100.0,
                    0.0,
                    0,
                    "red",
                    0,
                    graph
                )

                val level = Level(
                    1,
                    "No path fixture",
                    listOf(sink),
                    source
                )

                val layer =
                    views.stage.container()

                val controller =
                    SimulationController(
                        level = level,
                        simulationLayer = layer,
                        visualGraph = graph,
                        transform =
                            createGraphScreenTransform(
                                graph,
                                800,
                                600
                            )
                    )

                try {
                    controller.startSimulation()

                    views.stage.delay(
                        1200.milliseconds
                    )

                    assertTrue(
                        controller
                            .getActiveVehicles()
                            .isEmpty()
                    )

                    assertEquals(
                        0,
                        source.getSpawnCount()
                    )

                    assertEquals(
                        0,
                        layer.numChildren
                    )
                } finally {
                    controller.stopSimulation(
                        showResultScreen = false
                    )
                }
            }
        }

    @Test
    fun dynamicPathUsesMappedGraphSourceAndMatchingSink() =
        viewsTest {
            withStableSimulationGlobals {
                val levelGraph = Graph()

                val type = vehicleType(
                    color = "red",
                    maximumSpeed = 10.0,
                    acceleration = 1.0,
                    spawnSpeed = 0.0
                )

                val levelSource = Source(
                    0.0,
                    0.0,
                    0,
                    levelGraph,
                    0.0,
                    0,
                    mutableListOf(type),
                    0.0
                )

                val levelSink = Sink(
                    1000.0,
                    0.0,
                    0,
                    "red",
                    0,
                    levelGraph
                )

                val level = Level(
                    1,
                    "Dynamic path fixture",
                    listOf(levelSink),
                    levelSource
                )

                val visualGraph = Graph()

                val graphSource = Source(
                    -10.0,
                    0.0,
                    0,
                    visualGraph,
                    0.0,
                    0,
                    mutableListOf(),
                    0.0
                )

                val roadStart = Point(
                    0.0,
                    0.0,
                    0,
                    visualGraph
                )

                val roadEnd = Point(
                    1000.0,
                    0.0,
                    0,
                    visualGraph
                )

                val graphSink = Sink(
                    1000.0,
                    0.0,
                    0,
                    "red",
                    0,
                    visualGraph
                )

                visualGraph.addEdge(
                    Edge(
                        roadStart,
                        roadEnd,
                        1000.0,
                        visualGraph
                    )
                )

                val layer =
                    views.stage.container()

                val controller =
                    SimulationController(
                        level = level,
                        simulationLayer = layer,
                        visualGraph = visualGraph,
                        graphSourcesByLevelSource =
                            mapOf(
                                levelSource to
                                    graphSource
                            ),
                        graphSinks =
                            listOf(graphSink),
                        transform =
                            createGraphScreenTransform(
                                visualGraph,
                                800,
                                600
                            )
                    )

                try {
                    controller.startSimulation()

                    views.stage.delay(
                        1100.milliseconds
                    )

                    val vehicle =
                        controller
                            .getActiveVehicles()
                            .single()

                    assertSame(
                        roadStart,
                        vehicle.getCurrentPoint()
                    )

                    assertSame(
                        roadEnd,
                        vehicle.getPath().last()
                    )

                    assertEquals(
                        1,
                        levelSource.getSpawnCount()
                    )
                } finally {
                    controller.stopSimulation(
                        showResultScreen = false
                    )
                }
            }
        }

    @Test
    fun occupiedDynamicEdgeWeightIsRestoredAfterPathSearch() =
        viewsTest {
            withStableSimulationGlobals {
                val levelGraph = Graph()

                val stoppedType =
                    vehicleType(
                        color = "red",
                        maximumSpeed = 0.0,
                        acceleration = 0.0,
                        spawnSpeed = 0.0,
                        frequency = 0.1
                    )

                val levelSource = Source(
                    0.0,
                    0.0,
                    0,
                    levelGraph,
                    0.0,
                    0,
                    mutableListOf(
                        stoppedType,
                        stoppedType
                    ),
                    0.0
                )

                val levelSink = Sink(
                    1000.0,
                    0.0,
                    0,
                    "red",
                    0,
                    levelGraph
                )

                val level = Level(
                    1,
                    "Occupied edge fixture",
                    listOf(levelSink),
                    levelSource
                )

                val visualGraph = Graph()

                val graphSource = Source(
                    -1.0,
                    0.0,
                    0,
                    visualGraph,
                    0.0,
                    0,
                    mutableListOf(),
                    0.0
                )

                val roadStart = Point(
                    0.0,
                    0.0,
                    0,
                    visualGraph
                )

                val roadEnd = Point(
                    1000.0,
                    0.0,
                    0,
                    visualGraph
                )

                val graphSink = Sink(
                    1000.0,
                    0.0,
                    0,
                    "red",
                    0,
                    visualGraph
                )

                val originalWeight = 37.0

                val edge = Edge(
                    roadStart,
                    roadEnd,
                    originalWeight,
                    visualGraph
                )

                visualGraph.addEdge(edge)

                val controller =
                    SimulationController(
                        level = level,
                        simulationLayer =
                            views.stage.container(),
                        visualGraph = visualGraph,
                        graphSourcesByLevelSource =
                            mapOf(
                                levelSource to
                                    graphSource
                            ),
                        graphSinks =
                            listOf(graphSink),
                        transform =
                            createGraphScreenTransform(
                                visualGraph,
                                800,
                                600
                            )
                    )

                try {
                    controller.startSimulation()

                    /*
                     * First vehicle spawns at one second.
                     * The second path search sees the first
                     * vehicle occupying the edge.
                     */
                    views.stage.delay(
                        1350.milliseconds
                    )

                    assertEquals(
                        originalWeight,
                        edge.getWeight()
                    )

                    assertEquals(
                        1,
                        levelSource.getSpawnCount()
                    )

                    assertEquals(
                        1,
                        controller
                            .getActiveVehicles()
                            .size
                    )
                } finally {
                    controller.stopSimulation(
                        showResultScreen = false
                    )
                }
            }
        }

    @Test
    fun outgoingTransitionIsStoredAsVehicleTarget() =
        viewsTest {
            withStableSimulationGlobals {
                val levelGraph = Graph()

                val type = vehicleType(
                    color = "red",
                    maximumSpeed = 0.0,
                    acceleration = 0.0,
                    spawnSpeed = 0.0
                )

                val levelSource = Source(
                    0.0,
                    0.0,
                    0,
                    levelGraph,
                    0.0,
                    0,
                    mutableListOf(type),
                    0.0
                )

                val level = Level(
                    1,
                    "Outgoing transition fixture",
                    emptyList(),
                    levelSource
                )

                val visualGraph = Graph()

                val graphSource = Source(
                    -1.0,
                    0.0,
                    0,
                    visualGraph,
                    0.0,
                    0,
                    mutableListOf(),
                    0.0
                )

                val roadStart = Point(
                    0.0,
                    0.0,
                    0,
                    visualGraph
                )

                val transition = Transition(
                    x = 1000.0,
                    y = 0.0,
                    graph = visualGraph,
                    isSending = true,
                    fromField = "field-a",
                    toField = "field-b",
                    nodeId = "transition-out"
                )

                visualGraph.addEdge(
                    Edge(
                        roadStart,
                        transition,
                        1000.0,
                        visualGraph
                    )
                )

                level.addTransition(transition)

                val controller =
                    SimulationController(
                        level = level,
                        simulationLayer =
                            views.stage.container(),
                        visualGraph = visualGraph,
                        graphSourcesByLevelSource =
                            mapOf(
                                levelSource to
                                    graphSource
                            ),
                        transform =
                            createGraphScreenTransform(
                                visualGraph,
                                800,
                                600
                            )
                    )

                try {
                    controller.startSimulation()

                    views.stage.delay(
                        1100.milliseconds
                    )

                    val vehicle =
                        controller
                            .getActiveVehicles()
                            .single()

                    assertSame(
                        transition,
                        vehicle.getTargetTransition()
                    )

                    assertSame(
                        transition,
                        vehicle.getPath().last()
                    )
                } finally {
                    controller.stopSimulation(
                        showResultScreen = false
                    )
                }
            }
        }

    @Test
    fun truckAndMotorcycleVehiclesExerciseTypeSpecificRules() =
        viewsTest {
            withStableSimulationGlobals {
                val levelGraph = Graph()

                val truck = vehicleType(
                    name = "Truck",
                    color = "red",
                    maximumSpeed = 20.0,
                    acceleration = 1.0,
                    spawnSpeed = 0.0
                )

                val motorcycle = vehicleType(
                    name = "Motorcycle",
                    color = "blue",
                    maximumSpeed = 30.0,
                    acceleration = 1.0,
                    spawnSpeed = 0.0
                )

                val truckSource = Source(
                    0.0,
                    0.0,
                    0,
                    levelGraph,
                    0.0,
                    0,
                    mutableListOf(truck),
                    0.0
                )

                val motorcycleSource = Source(
                    0.0,
                    100.0,
                    0,
                    levelGraph,
                    0.0,
                    0,
                    mutableListOf(motorcycle),
                    0.0
                )

                val level = Level(
                    1,
                    "Vehicle rule types fixture",
                    emptyList(),
                    listOf(
                        truckSource,
                        motorcycleSource
                    )
                )

                val visualGraph = Graph()

                val truckStart = Point(
                    0.0,
                    0.0,
                    0,
                    visualGraph
                )

                val truckEnd = Point(
                    1000.0,
                    0.0,
                    0,
                    visualGraph
                )

                val motorcycleStart = Point(
                    0.0,
                    100.0,
                    0,
                    visualGraph
                )

                val motorcycleEnd = Point(
                    1000.0,
                    100.0,
                    0,
                    visualGraph
                )

                listOf(
                    truckStart,
                    truckEnd,
                    motorcycleStart,
                    motorcycleEnd
                ).forEach {
                    visualGraph.addPoint(it)
                }

                val controller =
                    SimulationController(
                        level = level,
                        simulationLayer =
                            views.stage.container(),
                        visualGraph = visualGraph,
                        sourcePathsByColor =
                            mapOf(
                                truckSource to
                                    mapOf(
                                        "red" to
                                            listOf(
                                                truckStart,
                                                truckEnd
                                            )
                                    ),
                                motorcycleSource to
                                    mapOf(
                                        "blue" to
                                            listOf(
                                                motorcycleStart,
                                                motorcycleEnd
                                            )
                                    )
                            ),
                        transform =
                            createGraphScreenTransform(
                                visualGraph,
                                800,
                                600
                            )
                    )

                try {
                    controller.startSimulation()

                    views.stage.delay(
                        1250.milliseconds
                    )

                    val names =
                        controller
                            .getActiveVehicles()
                            .map {
                                it.getType().getName()
                            }
                            .toSet()

                    assertTrue(
                        "Truck" in names
                    )

                    assertTrue(
                        "Motorcycle" in names
                    )
                } finally {
                    controller.stopSimulation(
                        showResultScreen = false
                    )
                }
            }
        }

    @Test
    fun malformedRemoteVehicleMessagesAreIgnored() =
        viewsTest {
            val fixture =
                createRemoteFixture(
                    sinkColors =
                        listOf("red")
                )

            try {
                /*
                 * No vehicleProperties.
                 */
                fixture.controller
                    .handleRemoteVehicleSpawn(
                        WebSocketMessage(
                            type =
                                "VEHICLE_ARRIVAL"
                        )
                    )

                /*
                 * Missing type.
                 */
                fixture.controller
                    .handleRemoteVehicleSpawn(
                        WebSocketMessage(
                            type =
                                "VEHICLE_ARRIVAL",
                            vehicleProperties =
                                buildJsonObject {
                                    put(
                                        "color",
                                        buildJsonObject {
                                            put("r", 255)
                                            put("g", 0)
                                            put("b", 0)
                                        }
                                    )
                                }
                        )
                    )

                /*
                 * Missing color.
                 */
                fixture.controller
                    .handleRemoteVehicleSpawn(
                        WebSocketMessage(
                            type =
                                "VEHICLE_ARRIVAL",
                            vehicleProperties =
                                buildJsonObject {
                                    put(
                                        "type",
                                        "Car"
                                    )
                                }
                        )
                    )

                /*
                 * Valid properties, but no matching
                 * transition node.
                 */
                fixture.controller
                    .handleRemoteVehicleSpawn(
                        arrivalMessage(
                            typeName = "Car",
                            red = 255,
                            green = 0,
                            blue = 0,
                            transitionNodeId =
                                "wrong-transition"
                        )
                    )

                assertTrue(
                    fixture.controller
                        .getActiveVehicles()
                        .isEmpty()
                )

                assertEquals(
                    0,
                    fixture.layer.numChildren
                )
            } finally {
                fixture.controller
                    .stopSimulation(
                        showResultScreen = false
                    )
            }
        }

    @Test
    fun remoteVehicleWithoutMatchingDestinationIsIgnored() =
        viewsTest {
            /*
             * Only a red sink exists, but the incoming
             * vehicle is blue. No outgoing transition
             * exists either.
             */
            val fixture =
                createRemoteFixture(
                    sinkColors =
                        listOf("red")
                )

            try {
                fixture.controller
                    .handleRemoteVehicleSpawn(
                        arrivalMessage(
                            typeName = "Car",
                            red = 0,
                            green = 0,
                            blue = 255
                        )
                    )

                assertTrue(
                    fixture.controller
                        .getActiveVehicles()
                        .isEmpty()
                )
            } finally {
                fixture.controller
                    .stopSimulation(
                        showResultScreen = false
                    )
            }
        }

    @Test
    fun remoteVehicleWithoutReachableRouteIsIgnored() =
        viewsTest {
            val fixture =
                createRemoteFixture(
                    sinkColors =
                        listOf("red"),
                    includeRoute = false
                )

            try {
                fixture.controller
                    .handleRemoteVehicleSpawn(
                        arrivalMessage(
                            typeName = "Car",
                            red = 255,
                            green = 0,
                            blue = 0
                        )
                    )

                assertTrue(
                    fixture.controller
                        .getActiveVehicles()
                        .isEmpty()
                )

                assertEquals(
                    0,
                    fixture.layer.numChildren
                )
            } finally {
                fixture.controller
                    .stopSimulation(
                        showResultScreen = false
                    )
            }
        }

    @Test
    fun remoteVehicleMessagesCreateEverySupportedVehicleType() =
        viewsTest {
            val fixture =
                createRemoteFixture(
                    sinkColors = listOf(
                        "red",
                        "green",
                        "yellow",
                        "blue"
                    )
                )

            val cases = listOf(
                RemoteVehicleCase(
                    typeName = "CAR",
                    red = 255,
                    green = 0,
                    blue = 0,
                    expectedTypeName = "Car",
                    expectedColor = "red"
                ),
                RemoteVehicleCase(
                    typeName = "bike",
                    red = 0,
                    green = 255,
                    blue = 0,
                    expectedTypeName = "Bike",
                    expectedColor = "green"
                ),
                RemoteVehicleCase(
                    typeName = "motorcycle",
                    red = 255,
                    green = 255,
                    blue = 0,
                    expectedTypeName = "Bike",
                    expectedColor = "yellow"
                ),
                RemoteVehicleCase(
                    typeName = "unknown-server-type",
                    red = 0,
                    green = 0,
                    blue = 255,
                    expectedTypeName = "Truck",
                    expectedColor = "blue"
                )
            )

            try {
                cases.forEach { case ->
                    fixture.controller
                        .handleRemoteVehicleSpawn(
                            arrivalMessage(
                                typeName =
                                    case.typeName,
                                red = case.red,
                                green = case.green,
                                blue = case.blue,
                                currentSpeed = 12.5
                            )
                        )

                    val vehicle =
                        fixture.controller
                            .getActiveVehicles()
                            .single()

                    assertEquals(
                        case.expectedTypeName,
                        vehicle
                            .getType()
                            .getName()
                    )

                    assertEquals(
                        case.expectedColor,
                        vehicle.getColor()
                    )

                    assertEquals(
                        12.5,
                        vehicle.getCurrentSpeed(),
                        0.000001
                    )

                    assertTrue(
                        fixture.layer.numChildren >
                            0
                    )

                    fixture.controller
                        .removeVehicle(vehicle)

                    assertTrue(
                        fixture.controller
                            .getActiveVehicles()
                            .isEmpty()
                    )

                    assertEquals(
                        0,
                        fixture.layer.numChildren
                    )
                }
            } finally {
                fixture.controller
                    .stopSimulation(
                        showResultScreen = false
                    )
            }
        }

    @Test
    fun departureIsIgnoredOfflineAndWithoutClient() =
        viewsTest {
            val previousOnlinePlay =
                Constants.onlinePlay

            val previousClient =
                ServerConnectionService.client

            val fixture =
                createRemoteFixture()

            val point = Point(
                20.0,
                20.0,
                0,
                fixture.graph
            )

            val vehicle = Vehicle(
                type = vehicleType(),
                currentPoint = point,
                color = "red",
                id = 500,
                roadNetwork =
                    fixture.level
                        .getRoadNetwork()
            )

            val outgoingTransition =
                Transition(
                    x = 30.0,
                    y = 20.0,
                    graph = fixture.graph,
                    isSending = true,
                    fromField = "field-a",
                    toField = "field-b",
                    nodeId = "transition-out"
                )

            try {
                Constants.onlinePlay = false
                ServerConnectionService.client = null

                fixture.controller
                    .handleDeparture(
                        vehicle,
                        outgoingTransition
                    )

                Constants.onlinePlay = true
                ServerConnectionService.client = null

                fixture.controller
                    .handleDeparture(
                        vehicle,
                        outgoingTransition
                    )

                assertNull(
                    ServerConnectionService.client
                )
            } finally {
                fixture.level
                    .getRoadNetwork()
                    .removeVehicle(vehicle)

                fixture.controller
                    .stopSimulation(
                        showResultScreen = false
                    )

                ServerConnectionService.client =
                    previousClient

                Constants.onlinePlay =
                    previousOnlinePlay
            }
        }

    @Test
    fun curveHelpersCoverRemainingBoundaryBranches() =
        viewsTest {
            val fixture =
                createBasicControllerFixture()

            val graph =
                fixture.graph

            val first = Point(
                0.0,
                0.0,
                0,
                graph
            )

            val second = Point(
                10.0,
                0.0,
                0,
                graph
            )

            /*
             * First and current point are identical,
             * therefore one triangle side has length 0.
             */
            assertNull(
                fixture.controller.curveRadius(
                    first,
                    first,
                    second
                )
            )

            assertTrue(
                fixture.controller
                    .curveKeysForRoute(
                        listOf(
                            first,
                            second
                        )
                    )
                    .isEmpty()
            )

            assertEquals(
                0,
                fixture.controller
                    .curveKeyCountForVehicle(
                        999_999
                    )
            )

            val vehicle = Vehicle(
                type = vehicleType(),
                currentPoint = first,
                color = "red",
                id = 700,
                roadNetwork =
                    fixture.level
                        .getRoadNetwork()
            )

            try {
                assertEquals(
                    0.0,
                    fixture.controller
                        .curveSpeedLimit(
                            vehicle,
                            0.0
                        )
                )

                assertEquals(
                    0.0,
                    fixture.controller
                        .curveSpeedLimit(
                            vehicle,
                            -10.0
                        )
                )
            } finally {
                fixture.level
                    .getRoadNetwork()
                    .removeVehicle(vehicle)
            }
        }

    private data class RemoteVehicleCase(
        val typeName: String,
        val red: Int,
        val green: Int,
        val blue: Int,
        val expectedTypeName: String,
        val expectedColor: String
    )
}
