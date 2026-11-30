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
import model.Position
import model.SimpleSimulationResult
import model.Sink
import model.Source
import model.Transition
import model.Vehicle
import model.VehicleType
import service.SimulationController
import service.renderer.createGraphScreenTransform
import service.server.WebSocketMessage
import utils.Constants
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class SimulationControllerTest1 : ViewsForTesting() {

    private data class Fixture(
        val controller: SimulationController,
        val level: Level,
        val graph: Graph,
        val layer: Container
    )

    private fun invokePrivate(
        target: Any,
        methodName: String,
        vararg arguments: Any?
    ): Any? {
        val method = target.javaClass.declaredMethods
            .firstOrNull {
                it.name == methodName &&
                    it.parameterCount == arguments.size
            }
            ?: error(
                "Private method '$methodName' with " +
                    "${arguments.size} parameters was not found."
            )

        method.isAccessible = true

        return method.invoke(
            target,
            *arguments
        )
    }

    private fun testType(
        name: String = "Car",
        color: String = "red",
        maximumSpeed: Double = 50.0,
        acceleration: Double = 10.0,
        startSpeed: Double = 0.0,
        timeDiff: Double = 1.0
    ): VehicleType {
        val length = when (name) {
            "Truck" -> 8.0
            "Motorcycle", "Bike" -> 2.0
            else -> 4.0
        }

        return VehicleType(
            name,
            length,
            color,
            maximumSpeed,
            acceleration,
            startSpeed,
            timeDiff
        )
    }

    private fun emptyFixture(
        onFinished: (SimpleSimulationResult) -> Unit = {}
    ): Fixture {
        val graph = Graph()

        val roadStart = Point(
            0.0,
            0.0,
            0,
            graph
        )

        val roadEnd = Point(
            100.0,
            0.0,
            0,
            graph
        )

        graph.addEdge(
            Edge(
                roadStart,
                roadEnd,
                100.0,
                graph
            )
        )

        val source = Source(
            -1.0,
            0.0,
            0,
            graph,
            0.0,
            0,
            mutableListOf(),
            0.0
        )

        val sink = Sink(
            101.0,
            0.0,
            0,
            "red",
            0,
            graph
        )

        val level = Level(
            1,
            "Coverage fixture",
            listOf(sink),
            source
        )

        level.attachGraph(graph)

        val layer = views.stage.container()

        val controller = SimulationController(
            level = level,
            simulationLayer = layer,
            visualGraph = graph,
            graphSinks = listOf(sink),
            onSimulationFinished = onFinished,
            transform = createGraphScreenTransform(
                graph,
                800,
                600
            )
        )

        return Fixture(
            controller,
            level,
            graph,
            layer
        )
    }

    @Test
    fun colorToNameCoversEveryBranch() = viewsTest {
        val controller = emptyFixture().controller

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
                10,
                5
            )
        )

        assertEquals(
            "green",
            controller.colorToName(
                10,
                255,
                5
            )
        )

        assertEquals(
            "blue",
            controller.colorToName(
                5,
                10,
                255
            )
        )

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
    fun congestionVolumeCoversAllThresholdBranches() = viewsTest {
        val controller = emptyFixture().controller
        val threshold =
            Constants.DEADLOCK_THRESHOLD_SECONDS

        assertEquals(
            0.1,
            controller.congestionWarningVolumeForTimer(
                0.0
            )
        )

        assertEquals(
            0.1,
            controller.congestionWarningVolumeForTimer(
                threshold / 3.0 - 0.001
            )
        )

        assertEquals(
            0.5,
            controller.congestionWarningVolumeForTimer(
                threshold / 3.0
            )
        )

        assertEquals(
            0.5,
            controller.congestionWarningVolumeForTimer(
                2.0 * threshold / 3.0 - 0.001
            )
        )

        assertEquals(
            1.0,
            controller.congestionWarningVolumeForTimer(
                2.0 * threshold / 3.0
            )
        )

        assertEquals(
            1.0,
            controller.congestionWarningVolumeForTimer(
                threshold
            )
        )
    }

    @Test
    fun startRejectsInvalidSimulationSpeed() = viewsTest {
        val previousSpeed =
            Constants.SIMULATION_SPEED

        val fixture = emptyFixture()

        try {
            Constants.SIMULATION_SPEED = 0

            val exception =
                assertFailsWith<IllegalArgumentException> {
                    fixture.controller.startSimulation()
                }

            assertTrue(
                exception.message.orEmpty()
                    .contains("greater than zero")
            )
        } finally {
            Constants.SIMULATION_SPEED =
                previousSpeed

            fixture.controller.stopSimulation(
                showResultScreen = false
            )
        }
    }

    @Test
    fun stopSimulationCoversRunningAndNonRunningBranches() =
        viewsTest {
            val previousSpeed =
                Constants.SIMULATION_SPEED

            var callbackCount = 0
            var result: SimpleSimulationResult? = null

            val fixture = emptyFixture {
                callbackCount++
                result = it
            }

            try {
                Constants.SIMULATION_SPEED = 1

                fixture.controller.stopSimulation()

                assertEquals(
                    0,
                    callbackCount
                )

                fixture.controller.startSimulation()

                fixture.controller.stopSimulation(
                    showResultScreen = false
                )

                assertEquals(
                    0,
                    callbackCount
                )

                fixture.controller.startSimulation()
                fixture.controller.stopSimulation()

                assertEquals(
                    1,
                    callbackCount
                )

                val finalResult =
                    assertNotNull(result)

                assertFalse(finalResult.isCongested)
                assertFalse(finalResult.isDeadlocked)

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
                fixture.controller.stopSimulation(
                    showResultScreen = false
                )

                Constants.SIMULATION_SPEED =
                    previousSpeed
            }
        }

    @Test
    fun privateBrakingCalculationsCoverAllBranches() =
        viewsTest {
            val controller = emptyFixture().controller

            assertNull(
                invokePrivate(
                    controller,
                    "calculateIntersectionBrakingSpeedLimit",
                    10.0,
                    0.0,
                    true
                )
            )

            assertEquals(
                0.0,
                invokePrivate(
                    controller,
                    "calculateIntersectionBrakingSpeedLimit",
                    0.0,
                    5.0,
                    true
                )
            )

            assertNull(
                invokePrivate(
                    controller,
                    "calculateIntersectionBrakingSpeedLimit",
                    -1.0,
                    5.0,
                    false
                )
            )

            val positiveResult =
                invokePrivate(
                    controller,
                    "calculateIntersectionBrakingSpeedLimit",
                    10.0,
                    5.0,
                    true
                ) as Double

            assertEquals(
                sqrt(100.0),
                positiveResult,
                0.000001
            )

            val truckLimit =
                invokePrivate(
                    controller,
                    "vehicleBrakingLimit",
                    testType(name = "Truck")
                ) as Double

            val motorcycleLimit =
                invokePrivate(
                    controller,
                    "vehicleBrakingLimit",
                    testType(name = "Motorcycle")
                ) as Double

            val carLimit =
                invokePrivate(
                    controller,
                    "vehicleBrakingLimit",
                    testType(name = "Car")
                ) as Double

            assertEquals(
                Constants.TRUCK_BRAKING_DECELERATION,
                truckLimit
            )

            assertEquals(
                Constants.MOTORCYCLE_BRAKING_DECELERATION,
                motorcycleLimit
            )

            assertEquals(
                Constants.CAR_BRAKING_DECELERATION,
                carLimit
            )
        }

    @Test
    fun segmentDistanceCoversDegenerateOutsideAndValidPositions() =
        viewsTest {
            val fixture = emptyFixture()
            val graph = fixture.graph
            val controller = fixture.controller

            val zeroLengthEnd = Point(
                0.0,
                0.0,
                0,
                graph
            )

            assertNull(
                invokePrivate(
                    controller,
                    "distanceFromSegmentStartIfOnSegment",
                    Position(0.0, 0.0),
                    zeroLengthEnd,
                    Position(0.0, 0.0)
                )
            )

            val segmentEnd = Point(
                10.0,
                0.0,
                0,
                graph
            )
            assertNull(
                invokePrivate(
                    controller,
                    "distanceFromSegmentStartIfOnSegment",
                    Position(0.0, 0.0),
                    segmentEnd,
                    Position(20.0, 0.0)
                )
            )

            assertNull(
                invokePrivate(
                    controller,
                    "distanceFromSegmentStartIfOnSegment",
                    Position(0.0, 0.0),
                    segmentEnd,
                    Position(5.0, 100.0)
                )
            )

            val distance =
                invokePrivate(
                    controller,
                    "distanceFromSegmentStartIfOnSegment",
                    Position(0.0, 0.0),
                    segmentEnd,
                    Position(5.0, 0.0)
                ) as Double

            assertEquals(
                5.0,
                distance,
                0.000001
            )
        }

    @Test
    fun followingRulesCoverLeaderAndFollowerCalculations() =
        viewsTest {
            val fixture = emptyFixture()
            val graph = fixture.graph
            val roadNetwork =
                fixture.level.getRoadNetwork()

            val start = Point(
                0.0,
                0.0,
                0,
                graph
            )

            val leaderPosition = Point(
                20.0,
                0.0,
                0,
                graph
            )

            val end = Point(
                100.0,
                0.0,
                0,
                graph
            )

            val follower = Vehicle(
                type = testType(),
                currentPoint = start,
                color = "red",
                id = 100,
                roadNetwork = roadNetwork,
                path = mutableListOf(end),
                initialSpeed = 10.0
            )

            val leader = Vehicle(
                type = testType(),
                currentPoint = leaderPosition,
                color = "red",
                id = 101,
                roadNetwork = roadNetwork,
                path = mutableListOf(end),
                initialSpeed = 5.0
            )

            try {
                @Suppress("UNCHECKED_CAST")
                val speedLimits =
                    invokePrivate(
                        fixture.controller,
                        "calculateFollowingSpeedLimits",
                        listOf(follower, leader)
                    ) as Map<Int, Double>

                @Suppress("UNCHECKED_CAST")
                val travelLimits =
                    invokePrivate(
                        fixture.controller,
                        "calculateFollowingTravelLimits",
                        listOf(follower, leader)
                    ) as Map<Int, Double>

                assertTrue(
                    follower.getId() in speedLimits
                )

                assertTrue(
                    follower.getId() in travelLimits
                )

                assertTrue(
                    speedLimits.getValue(
                        follower.getId()
                    ) >= leader.getCurrentSpeed()
                )

                assertTrue(
                    travelLimits.getValue(
                        follower.getId()
                    ) >= 0.0
                )
            } finally {
                roadNetwork.removeVehicle(follower)
                roadNetwork.removeVehicle(leader)
            }
        }

    @Test
    fun intersectionHelpersFindUpcomingIntersectionAndLimitSpeed() =
        viewsTest {
            val graph = Graph()

            val incoming = Point(
                0.0,
                0.0,
                0,
                graph
            )

            val intersection = Point(
                100.0,
                0.0,
                0,
                graph
            )

            val exit = Point(
                200.0,
                0.0,
                0,
                graph
            )

            val branchUp = Point(
                100.0,
                100.0,
                0,
                graph
            )

            val branchDown = Point(
                100.0,
                -100.0,
                0,
                graph
            )

            graph.addEdge(
                Edge(
                    incoming,
                    intersection,
                    100.0,
                    graph
                )
            )

            graph.addEdge(
                Edge(
                    intersection,
                    exit,
                    100.0,
                    graph
                )
            )

            graph.addEdge(
                Edge(
                    intersection,
                    branchUp,
                    100.0,
                    graph
                )
            )

            graph.addEdge(
                Edge(
                    intersection,
                    branchDown,
                    100.0,
                    graph
                )
            )

            val source = Source(
                -1.0,
                0.0,
                0,
                graph,
                0.0,
                0,
                mutableListOf(),
                0.0
            )

            val sink = Sink(
                201.0,
                0.0,
                0,
                "red",
                0,
                graph
            )

            val level = Level(
                1,
                "Intersection fixture",
                listOf(sink),
                source
            )

            level.attachGraph(graph)

            val controller = SimulationController(
                level = level,
                simulationLayer =
                    views.stage.container(),
                visualGraph = graph,
                transform =
                    createGraphScreenTransform(
                        graph,
                        800,
                        600
                    )
            )

            val vehicle = Vehicle(
                type = testType(
                    maximumSpeed = 100.0,
                    startSpeed = 50.0
                ),
                currentPoint = incoming,
                color = "red",
                id = 200,
                roadNetwork = level.getRoadNetwork(),
                path = mutableListOf(
                    intersection,
                    exit
                ),
                initialSpeed = 20.0
            )

            try {
                assertTrue(
                    level.getRoadNetwork()
                        .isIntersection(intersection)
                )

                val upcoming =
                    invokePrivate(
                        controller,
                        "findUpcomingIntersection",
                        vehicle
                    )

                assertNotNull(upcoming)

                val approachDistance =
                    invokePrivate(
                        controller,
                        "intersectionApproachDistance",
                        vehicle
                    ) as Double

                assertTrue(
                    approachDistance > 0.0
                )
                level.getRoadNetwork()
                    .registerIntersectionWait(
                        vehicle,
                        incoming,
                        intersection
                    )

                @Suppress("UNCHECKED_CAST")
                val limits =
                    invokePrivate(
                        controller,
                        "calculateIntersectionSpeedLimits",
                        listOf(vehicle)
                    ) as Map<Int, Double>

                assertTrue(
                    vehicle.getId() in limits
                )
            } finally {
                level.getRoadNetwork()
                    .removeVehicle(vehicle)
            }
        }

    @Test
    fun dynamicPathToOutgoingTransitionIsUsedForSpawn() =
        viewsTest {
            val previousOnlinePlay =
                Constants.onlinePlay

            val previousSpeed =
                Constants.SIMULATION_SPEED

            val levelGraph = Graph()

            val vehicleType =
                testType(
                    maximumSpeed = 0.0,
                    acceleration = 0.0,
                    startSpeed = 0.0
                )

            val levelSource = Source(
                0.0,
                0.0,
                0,
                levelGraph,
                0.0,
                0,
                mutableListOf(vehicleType),
                0.0
            )

            val level = Level(
                1,
                "Transition spawn fixture",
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
                x = 100.0,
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
                    100.0,
                    visualGraph
                )
            )

            level.addTransition(transition)

            val controller = SimulationController(
                level = level,
                simulationLayer =
                    views.stage.container(),
                visualGraph = visualGraph,
                graphSourcesByLevelSource =
                    mapOf(
                        levelSource to graphSource
                    ),
                transform =
                    createGraphScreenTransform(
                        visualGraph,
                        800,
                        600
                    )
            )

            try {
                Constants.onlinePlay = false
                Constants.SIMULATION_SPEED = 1

                controller.startSimulation()

                views.stage.delay(
                    1100.milliseconds
                )

                val vehicle =
                    controller.getActiveVehicles()
                        .single()

                assertSame(
                    roadStart,
                    vehicle.getCurrentPoint()
                )

                assertSame(
                    transition,
                    vehicle.getPath().last()
                )

                assertSame(
                    transition,
                    vehicle.getTargetTransition()
                )
            } finally {
                controller.stopSimulation(
                    showResultScreen = false
                )

                Constants.onlinePlay =
                    previousOnlinePlay

                Constants.SIMULATION_SPEED =
                    previousSpeed
            }
        }

    @Test
    fun malformedRemoteMessagesAreIgnored() = viewsTest {
        val fixture = remoteFixture()

        try {
            fixture.controller.handleRemoteVehicleSpawn(
                WebSocketMessage(
                    type = "VEHICLE_ARRIVAL"
                )
            )

            fixture.controller.handleRemoteVehicleSpawn(
                WebSocketMessage(
                    type = "VEHICLE_ARRIVAL",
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

            fixture.controller.handleRemoteVehicleSpawn(
                WebSocketMessage(
                    type = "VEHICLE_ARRIVAL",
                    vehicleProperties =
                        buildJsonObject {
                            put("type", "Car")
                        }
                )
            )

            fixture.controller.handleRemoteVehicleSpawn(
                remoteMessage(
                    typeName = "Car",
                    red = 255,
                    green = 0,
                    blue = 0,
                    nodeId = "unknown-node"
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
            fixture.controller.stopSimulation(
                showResultScreen = false
            )
        }
    }

    @Test
    fun remoteMessagesCreateCarBikeMotorcycleAndTruck() =
        viewsTest {
            val fixture = remoteFixture()

            val cases = listOf(
                RemoteCase(
                    "car",
                    255,
                    0,
                    0,
                    "Car",
                    "red"
                ),
                RemoteCase(
                    "bike",
                    0,
                    255,
                    0,
                    "Bike",
                    "green"
                ),
                RemoteCase(
                    "motorcycle",
                    255,
                    255,
                    0,
                    "Bike",
                    "yellow"
                ),
                RemoteCase(
                    "unknown-type",
                    0,
                    0,
                    255,
                    "Truck",
                    "blue"
                )
            )

            try {
                cases.forEach { case ->
                    fixture.controller
                        .handleRemoteVehicleSpawn(
                            remoteMessage(
                                typeName =
                                    case.inputType,
                                red = case.red,
                                green = case.green,
                                blue = case.blue
                            )
                        )

                    val vehicle =
                        fixture.controller
                            .getActiveVehicles()
                            .single()

                    assertEquals(
                        case.expectedType,
                        vehicle.getType().getName()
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
                        fixture.layer.numChildren > 0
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
                fixture.controller.stopSimulation(
                    showResultScreen = false
                )
            }
        }

    @Test
    fun debugGraphAnalysisCoversFormattingAndDuplicateEdges() =
        viewsTest {
            val graph = Graph()

            val center = Point(
                0.0,
                0.0,
                0,
                graph
            )

            val left = Point(
                -10.0,
                0.0,
                0,
                graph
            )

            val right = Point(
                10.0,
                0.0,
                0,
                graph
            )

            val top = Point(
                0.0,
                10.0,
                0,
                graph
            )

            graph.addEdge(
                Edge(
                    left,
                    center,
                    1.0,
                    graph
                )
            )

            graph.addEdge(
                Edge(
                    left,
                    center,
                    2.0,
                    graph
                )
            )

            graph.addEdge(
                Edge(
                    center,
                    right,
                    1.0,
                    graph
                )
            )

            graph.addEdge(
                Edge(
                    center,
                    top,
                    1.0,
                    graph
                )
            )

            val source = Source(
                -20.0,
                0.0,
                0,
                graph,
                0.0,
                0,
                mutableListOf(),
                0.0
            )

            val level = Level(
                1,
                "Debug graph fixture",
                emptyList(),
                source
            )

            level.attachGraph(graph)

            val controller = SimulationController(
                level = level,
                simulationLayer =
                    views.stage.container(),
                visualGraph = graph,
                transform =
                    createGraphScreenTransform(
                        graph,
                        800,
                        600
                    )
            )

            invokePrivate(
                controller,
                "printGraphDebugAnalysis",
                graph,
                level.getRoadNetwork()
            )


            assertTrue(
                graph.getEdges().isNotEmpty()
            )
        }

    private data class RemoteCase(
        val inputType: String,
        val red: Int,
        val green: Int,
        val blue: Int,
        val expectedType: String,
        val expectedColor: String
    )

    private fun remoteFixture(): Fixture {
        val graph = Graph()

        val source = Source(
            -10.0,
            0.0,
            0,
            graph,
            0.0,
            0,
            mutableListOf(),
            0.0
        )

        val sinks = listOf(
            Sink(
                101.0,
                0.0,
                0,
                "red",
                0,
                graph
            ),
            Sink(
                101.0,
                1.0,
                0,
                "green",
                0,
                graph
            ),
            Sink(
                101.0,
                2.0,
                0,
                "yellow",
                0,
                graph
            ),
            Sink(
                101.0,
                3.0,
                0,
                "blue",
                0,
                graph
            )
        )

        val level = Level(
            1,
            "Remote fixture",
            sinks,
            source
        )

        val transition = Transition(
            x = 0.0,
            y = 0.0,
            graph = graph,
            isSending = false,
            fromField = "field-b",
            toField = "field-a",
            nodeId = "transition-in"
        )

        level.addTransition(transition)

        val roadStart = Point(
            1.0,
            0.0,
            0,
            graph
        )

        val roadEnd = Point(
            100.0,
            0.0,
            0,
            graph
        )

        graph.addEdge(
            Edge(
                transition,
                roadStart,
                1.0,
                graph
            )
        )

        graph.addEdge(
            Edge(
                roadStart,
                roadEnd,
                99.0,
                graph
            )
        )

        level.attachGraph(graph)

        val layer =
            views.stage.container()

        val controller = SimulationController(
            level = level,
            simulationLayer = layer,
            visualGraph = graph,
            graphSinks = sinks,
            transform =
                createGraphScreenTransform(
                    graph,
                    800,
                    600
                )
        )

        return Fixture(
            controller,
            level,
            graph,
            layer
        )
    }

    private fun remoteMessage(
        typeName: String,
        red: Int,
        green: Int,
        blue: Int,
        nodeId: String = "transition-in"
    ): WebSocketMessage {
        return WebSocketMessage(
            type = "VEHICLE_ARRIVAL",
            transitionNodeId = nodeId,
            fromFieldId = "field-b",
            toFieldId = "field-a",
            vehicleProperties =
                buildJsonObject {
                    put("type", typeName)
                    put("currentSpeed", 12.5)

                    put(
                        "color",
                        buildJsonObject {
                            put("r", red)
                            put("g", green)
                            put("b", blue)
                        }
                    )
                }
        )
    }
}
