package controller

import korlibs.korge.scene.sceneContainer
import korlibs.korge.tests.ViewsForTesting
import korlibs.korge.time.delay
import korlibs.korge.view.Container
import korlibs.korge.view.container
import korlibs.time.milliseconds
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import model.Graph
import model.Edge
import model.Level
import model.Point
import model.Sink
import model.Source
import model.Transition
import model.VehicleType
import model.SimpleSimulationResult
import service.SimulationController
import service.renderer.createGraphScreenTransform
import service.server.WebSocketMessage
import utils.Constants
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue


class SimulationControllerTest : ViewsForTesting() {

    @Test
    fun testSimulationLifecycleAndSpawning() = viewsTest {
        // creates a roadnetwork with sink and source
        val levelGraph = Graph()
        val source =
            Source(
                0.0,
                0.0,
                0,
                levelGraph,
                0.0,
                0,
                mutableListOf(testType("red")),
                0.0
            )
        val sink = Sink(30.0, 0.0, 0, "red", 0, levelGraph)
        val level = Level(1, "Test Level", listOf(sink), source)

        val visualGraph = Graph()
        val startPoint = Point(0.0, 0.0, 0, visualGraph)
        val endPoint = Point(30.0, 0.0, 0, visualGraph)
        visualGraph.addPoint(startPoint)
        visualGraph.addPoint(endPoint)

        val container = sceneContainer()
        val simulationLayer = container.container()
        val transform = createGraphScreenTransform(visualGraph, 800, 600)

        val controller = SimulationController(
            level = level,
            simulationLayer = simulationLayer,
            transform = transform,
            visualGraph = visualGraph,
            pathPoints = visualGraph.getPoints(),
            pixelsPerMeter = 4.8
        )

        controller.startSimulation()

        // right after the start no vehicle should be visible

        assertEquals(0, simulationLayer.numChildren)

        delay(1100.milliseconds)
        // after spawnrate the first vehicle should be spawned
        assertTrue(simulationLayer.numChildren > 0)
        assertEquals(1, source.getSpawnCount())

        delay(8000.milliseconds)
        // after simulation ends all vehicles must be removed
        assertEquals(0, simulationLayer.numChildren)
    }

    @Test
    fun testSpawnLimitIsStrictlyEnforced() = viewsTest {
        // Ensures that no more vehicles than the configured spawn count are ever generated.
        val levelGraph = Graph()
        val source =
            Source(
                0.0,
                0.0,
                0,
                levelGraph,
                0.0,
                0,
                mutableListOf(testType("blue"), testType("blue")),
                0.0
            )
        val sink = Sink(1.0, 0.0, 0, "red", 0, levelGraph)
        val level = Level(1, "Test Level", listOf(sink), source)

        val visualGraph = Graph()
        visualGraph.addPoint(Point(0.0, 0.0, 0, visualGraph))
        visualGraph.addPoint(Point(1.0, 0.0, 0, visualGraph))

        val container = sceneContainer()
        val simulationLayer = container.container()
        val transform = createGraphScreenTransform(visualGraph, 800, 600)

        val controller = SimulationController(
            level,
            simulationLayer,
            visualGraph,
            transform = transform,
            pathPoints = visualGraph.getPoints(),
            pixelsPerMeter = 4.8
        )

        controller.startSimulation()

        delay(9000.milliseconds)
        // all vehicles should be removed
        assertTrue(controller.getActiveVehicles().isEmpty())
        assertEquals(0, simulationLayer.numChildren)
    }


    @Test
    fun testManualVehicleRemoval() = viewsTest {
        // tests manual removing from vehcile from simulation
        val levelGraph = Graph()
        val source = Source(0.0, 0.0, 0, levelGraph,0.0,  0,  mutableListOf(testType("blue")), 0.0)
        val sink = Sink(1.0, 0.0, 0, "red", 0, levelGraph)
        val level = Level(1, "Test Level", listOf(sink), source)

        val visualGraph = Graph()
        visualGraph.addPoint(Point(0.0, 0.0, 0, visualGraph))
        visualGraph.addPoint(Point(10.0, 0.0, 0, visualGraph))

        val container = sceneContainer()
        val simulationLayer = container.container()
        val transform = createGraphScreenTransform(visualGraph, 800, 600)

        val controller =
            SimulationController(
                level,
                simulationLayer,
                visualGraph,
                transform = transform,
                pathPoints = visualGraph.getPoints(),
                pixelsPerMeter = 4.8
            )

        controller.startSimulation()
        delay(1000.milliseconds)

        // vehicle spawned successfully
        assertEquals(1, controller.getActiveVehicles().size)
        val testVehicle = controller.getActiveVehicles().first()

        controller.removeVehicle(testVehicle)

        // vehicle removed successfully
        assertTrue(controller.getActiveVehicles().isEmpty())
        assertEquals(0, sink.getReceivedCount())
    }

    @Test
    fun testVehicleReachesSinkAndIncreasesCount() = viewsTest {
        // tests if a vehicle reaches a sink and increases the count successfully
        val levelGraph = Graph()
        val source = Source(0.0, 0.0, 0, levelGraph,0.0,  0,  mutableListOf(testType("blue")), 0.0)

        val sink = Sink(10.0, 0.0, 0, "red", 0, levelGraph)
        val level = Level(1, "Test Level", listOf(sink), source)

        val visualGraph = Graph()
        val startPoint = Point(0.0, 0.0, 0, visualGraph)
        visualGraph.addPoint(startPoint)
        visualGraph.addPoint(sink)

        val container = sceneContainer()
        val simulationLayer = container.container()
        val transform = createGraphScreenTransform(visualGraph, 800, 600)

        val controller = SimulationController(
            level = level,
            simulationLayer = simulationLayer,
            transform = transform,
            visualGraph = visualGraph,
            pathPoints = listOf(startPoint, sink),
            pixelsPerMeter = 4.8
        )

        controller.startSimulation()

        delay(1200.milliseconds)

        // vehicle exists but hasn't reached the sink yet
        assertEquals(1, controller.getActiveVehicles().size)
        assertEquals(0, sink.getReceivedCount())

        delay(7000.milliseconds)

        // vehicle got removed and sink counter got increased
        assertTrue(controller.getActiveVehicles().isEmpty())
        assertEquals(0, simulationLayer.numChildren)
        assertEquals(1, sink.getReceivedCount())
    }

    @Test
    fun testSimulationUsesWorkingCopyOfSourceQueue() = viewsTest {
        val levelGraph = Graph()
        val originalQueue = mutableListOf(testType("blue"))
        val source = Source(0.0, 0.0, 0, levelGraph,0.0, 0, originalQueue, 0.0)
        val sink = Sink(1.0, 0.0, 0, "red", 0, levelGraph)
        val level = Level(1, "Test Level", listOf(sink), source)

        val visualGraph = Graph()
        val startPoint = Point(0.0, 0.0, 0, visualGraph)
        val endPoint = Point(1.0, 0.0, 0, visualGraph)
        visualGraph.addPoint(startPoint)
        visualGraph.addPoint(endPoint)

        val container = sceneContainer()
        val simulationLayer = container.container()
        val transform = createGraphScreenTransform(visualGraph, 800, 600)

        val controller = SimulationController(
            level = level,
            simulationLayer = simulationLayer,
            transform = transform,
            visualGraph = visualGraph,
            pathPoints = listOf(startPoint, endPoint),
            pixelsPerMeter = 4.8
        )

        controller.startSimulation()
        delay(2000.milliseconds)

        // Source queue must be unchanged
        assertEquals(listOf(testType("blue")), source.getVehicleSpawnQueue())
    }

    @Test
    fun testSimulationSpawnsFromMultipleSources() = viewsTest {
        val levelGraph = Graph()
        val firstSource =
            Source(0.0, 0.0, 0, levelGraph,0.0, 0, mutableListOf(testType("blue")), 0.0)
        val secondSource =
            Source(0.0, 10.0, 0, levelGraph,0.0,  0,  mutableListOf(testType("red")), 0.0)
        val sink = Sink(100.0, 0.0, 0, "red", 0, levelGraph)
        val level = Level(1, "Multi Source Test Level", listOf(sink), listOf(firstSource, secondSource))

        val visualGraph = Graph()
        val firstStartPoint = Point(0.0, 0.0, 0, visualGraph)
        val firstEndPoint = Point(100.0, 0.0, 0, visualGraph)
        val secondStartPoint = Point(0.0, 10.0, 0, visualGraph)
        val secondEndPoint = Point(100.0, 10.0, 0, visualGraph)
        listOf(firstStartPoint, firstEndPoint, secondStartPoint, secondEndPoint).forEach { visualGraph.addPoint(it) }

        val container = sceneContainer()
        val simulationLayer = container.container()
        val transform = createGraphScreenTransform(visualGraph, 800, 600)

        val controller = SimulationController(
            level = level,
            simulationLayer = simulationLayer,
            transform = transform,
            visualGraph = visualGraph,
            sourcePathsByColor = linkedMapOf(
                firstSource to mapOf("blue" to listOf(firstStartPoint, firstEndPoint)),
                secondSource to mapOf("red" to listOf(secondStartPoint, secondEndPoint))
            ),
            pixelsPerMeter = 4.8
        )

        controller.startSimulation()
        delay(1100.milliseconds)

        // both sources must spawn exact one vehicle
        assertEquals(2, controller.getActiveVehicles().size)
        assertEquals(1, firstSource.getSpawnCount())
        assertEquals(1, secondSource.getSpawnCount())
    }

    @Test
    fun testCollisionAvoidancePreventsOverlap() = viewsTest {
        val levelGraph = Graph()
        val queue = mutableListOf(testType("red"), testType("red"), testType("red"))
        val source = Source(0.0, 0.0, 0, levelGraph,0.0,  0, queue, 0.0)
        val sink = Sink(100.0, 0.0, 0, "red", 0, levelGraph)
        val level = Level(1, "Test Level", listOf(sink), source)

        val visualGraph = Graph()
        val p1 = Point(0.0, 0.0, 0, visualGraph)
        val p2 = Point(100.0, 0.0, 0, visualGraph)
        visualGraph.addPoint(p1)
        visualGraph.addPoint(p2)

        val container = sceneContainer()
        val simulationLayer = container.container()
        val transform = createGraphScreenTransform(visualGraph, 800, 600)

        val controller = SimulationController(
            level = level,
            simulationLayer = simulationLayer,
            transform = transform,
            visualGraph = visualGraph,
            pathPoints = listOf(p1, p2),
            pixelsPerMeter = 4.8
        )

        controller.startSimulation()
        delay(2000.milliseconds)

        val vehicles = controller.getActiveVehicles()
        assertEquals(2, vehicles.size)

        val pos1 = vehicles[0].getCurrentPosition()
        val pos2 = vehicles[1].getCurrentPosition()
        val dx = pos1.x - pos2.x
        val dy = pos1.y - pos2.y
        val centerDistance = kotlin.math.sqrt(dx * dx + dy * dy)
        // vehicles must not overlap
        assertTrue(centerDistance > 3.0)
    }

    @Test
    fun testCongestionDetectedWhenSourceBlocked() = viewsTest {
        val levelGraph = Graph()

        val source = Source(
            0.0, 0.0, 0,
            levelGraph,
            0.0,
            0,
            mutableListOf(
                VehicleType(
                    "Car",
                    4.0,
                    "red",
                    2.0,
                    1.0,
                    1.0,
                    0.5
                ),
                VehicleType(
                    "Car",
                    4.0,
                    "red",
                    0.0,
                    0.0,
                    0.0,
                    0.5
                )
            ),
            0.0
        )

        val sink = Sink(100.0, 0.0, 0, "red", 0, levelGraph)

        val level = Level(
            1,
            "Congestion Test",
            listOf(sink),
            source
        )

        val visualGraph = Graph()

        val start = Point(0.0, 0.0, 0, visualGraph)
        val end = Point(100.0, 0.0, 0, visualGraph)

        visualGraph.addPoint(start)
        visualGraph.addPoint(end)

        val simulationLayer = sceneContainer().container()

        var result: SimpleSimulationResult? = null

        val controller = SimulationController(
            level = level,
            simulationLayer = simulationLayer,
            transform = createGraphScreenTransform(
                visualGraph,
                800,
                600
            ),
            visualGraph = visualGraph,
            pathPoints = listOf(start, end),
            pixelsPerMeter = 4.8,
            onSimulationFinished = {
                result = it
            }
        )

        controller.startSimulation()

        repeat(1200) {
            if (result != null) return@repeat
            delay(10.milliseconds)
        }

        // the simulation must be end caused of the blocked source
        assertNotNull(result)
        assertFalse(result.isDeadlocked)
        assertTrue(result.isCongested)
    }

    @Test
    fun testBlockedSpawnDoesNotIncreaseSpawnCount() = viewsTest {
        // verifies that a blocked spawn is not counted as a successful spawn.
        val levelGraph = Graph()

        val source = Source(
            0.0, 0.0, 0,
            levelGraph,
            0.0,
            0,
            mutableListOf(
                testType("blue"),
                testType("blue")
            ),
            0.0
        )

        val sink = Sink(100.0, 0.0, 0, "red", 0, levelGraph)

        val level = Level(
            1,
            "Spawn Count Test",
            listOf(sink),
            source
        )

        val visualGraph = Graph()

        val start = Point(0.0, 0.0, 0, visualGraph)
        val end = Point(100.0, 0.0, 0, visualGraph)

        visualGraph.addPoint(start)
        visualGraph.addPoint(end)

        val controller = SimulationController(
            level = level,
            simulationLayer = sceneContainer().container(),
            transform = createGraphScreenTransform(
                visualGraph,
                800,
                600
            ),
            visualGraph = visualGraph,
            pathPoints = listOf(start, end)
        )

        controller.startSimulation()

        delay(1000.milliseconds)

        assertEquals(1, source.getSpawnCount())
    }

    @Test
    fun testSimulationStopsAfterCongestion() = viewsTest {
        val levelGraph = Graph()

        val source = Source(
            0.0, 0.0, 0,
            levelGraph,
            0.0,
            0,
            mutableListOf(
                testType("red"),
                testType("red")
            ),
            0.0
        )

        val sink = Sink(100.0, 0.0, 0, "red", 0, levelGraph)

        val level = Level(
            1,
            "Stop Test",
            listOf(sink),
            source
        )

        val visualGraph = Graph()

        val start = Point(0.0, 0.0, 0, visualGraph)
        val end = Point(100.0, 0.0, 0, visualGraph)

        visualGraph.addPoint(start)
        visualGraph.addPoint(end)

        var result: SimpleSimulationResult? = null

        val controller = SimulationController(
            level = level,
            simulationLayer = sceneContainer().container(),
            transform = createGraphScreenTransform(
                visualGraph,
                800,
                600
            ),
            visualGraph = visualGraph,
            pathPoints = listOf(start, end),
            onSimulationFinished = {
                result = it
            }
        )

        controller.startSimulation()

        repeat(1000) {
            if (result != null) return@repeat
            delay(10.milliseconds)
        }

        assertNotNull(result)
        assertTrue(controller.getActiveVehicles().isEmpty())
    }

    @Test
    fun testColorBasedPathSelectionUsesMatchingPathForSpawnedVehicle() = viewsTest {
        val levelGraph = Graph()
        val source = Source(
            0.0, 0.0, 0, levelGraph,0.0,
             0, mutableListOf(testType("red"), testType("blue", 1.5)),
            0.0
        )
        val redSink = Sink(1200.0, 0.0, 0, "red", 0, levelGraph)
        val blueSink = Sink(1200.0, 10.0, 0, "blue", 0, levelGraph)
        val level = Level(1, "Color Path Test", listOf(redSink, blueSink), source)

        val visualGraph = Graph()
        val redStart = Point(0.0, 0.0, 0, visualGraph)
        val redTarget = Sink(1200.0, 0.0, 0, "red", 0, visualGraph)
        val blueStart = Point(0.0, 10.0, 0, visualGraph)
        val blueTarget = Sink(1200.0, 10.0, 0, "blue", 0, visualGraph)
        listOf(redStart, redTarget, blueStart, blueTarget).forEach { visualGraph.addPoint(it) }

        val container = sceneContainer()
        val simulationLayer = container.container()
        val transform = createGraphScreenTransform(visualGraph, 800, 600)

        val controller = SimulationController(
            level = level,
            simulationLayer = simulationLayer,
            transform = transform,
            visualGraph = visualGraph,
            sourcePathsByColor = mapOf(
                source to mapOf(
                    "red" to listOf(redStart, redTarget),
                    "blue" to listOf(blueStart, blueTarget)
                )
            ),
            pixelsPerMeter = 4.8
        )

        controller.startSimulation()
        delay(1000.milliseconds)

        // Checks if the red car is heading to the red sink.
        assertEquals(1, controller.getActiveVehicles().size)
        val spawnedVehicle = controller.getActiveVehicles().first()
        assertEquals("red", spawnedVehicle.getColor())
        assertSame(redStart, spawnedVehicle.getCurrentPoint())
        assertEquals(1, spawnedVehicle.getPath().size)
        assertSame(redTarget, spawnedVehicle.getPath().first())

        // Waits for the blue car to be spawned.
        var blueVehicle = controller.getActiveVehicles().firstOrNull { it.getColor() == "blue" }
        repeat(20) {
            if (blueVehicle != null) return@repeat
            delay(100.milliseconds)
            blueVehicle = controller.getActiveVehicles().firstOrNull { it.getColor() == "blue" }
        }

        // Checks if the blue car is heading to the blue sink.
        val spawnedBlueVehicle = assertNotNull(blueVehicle)
        assertSame(blueStart, spawnedBlueVehicle.getCurrentPoint())
        assertEquals(1, spawnedBlueVehicle.getPath().size)
        assertSame(blueTarget, spawnedBlueVehicle.getPath().first())
    }

    @Test
    fun vehicleArrivalCreatesLocalVehiclesWithTransferredTypeColorSpeedAndRecalculatedPath() = viewsTest {
        val graph = Graph()
        val localSource = Source(0.0, 100.0, 0, graph, 0.0, 0, mutableListOf(), 0.0)
        val transition = Transition(
            x = 0.0,
            y = 0.0,
            elevation = 0,
            graph = graph,
            isSending = false,
            fromField = "field-left",
            toField = "field-right",
            nodeId = "transition-arrival"
        )
        val entryRoad = Point(0.0, 0.0, 0, graph)
        val redRoad = Point(100.0, 0.0, 0, graph)
        val blueRoad = Point(100.0, 20.0, 0, graph)
        val greenRoad = Point(100.0, 40.0, 0, graph)
        val redSink = Sink(100.0, 0.0, 0, "red", 0, graph)
        val blueSink = Sink(100.0, 20.0, 0, "blue", 0, graph)
        val greenSink = Sink(100.0, 40.0, 0, "green", 0, graph)

        listOf(
            Edge(entryRoad, redRoad, 10.0, graph),
            Edge(entryRoad, blueRoad, 10.0, graph),
            Edge(entryRoad, greenRoad, 10.0, graph)
        ).forEach { graph.addEdge(it) }

        val level = Level(
            id = 1,
            description = "Arrival Handover Test",
            sinks = listOf(redSink, blueSink, greenSink),
            sources = listOf(localSource),
            transitions = mutableListOf(transition)
        )
        val controller = SimulationController(
            level = level,
            simulationLayer = sceneContainer().container(),
            transform = createGraphScreenTransform(graph, 800, 600),
            visualGraph = graph,
            graphSinks = listOf(redSink, blueSink, greenSink),
            pixelsPerMeter = 4.8
        )

        val arrivals = listOf(
            RemoteArrivalSpec("Car", 255, 0, 0, "Car", "red", 8.25, redRoad),
            RemoteArrivalSpec("Bike", 0, 0, 255, "Bike", "blue", 9.5, blueRoad),
            RemoteArrivalSpec("Truck", 0, 255, 0, "Truck", "green", 10.75, greenRoad)
        )

        arrivals.forEach { spec ->
            controller.handleRemoteVehicleSpawn(remoteArrivalMessage(spec))
        }

        assertEquals(arrivals.size, controller.getActiveVehicles().size)
        arrivals.forEach { spec ->
            val vehicle = controller.getActiveVehicles().first { vehicle ->
                vehicle.getType().getName() == spec.expectedTypeName
            }

            assertEquals(spec.expectedColor, vehicle.getColor())
            assertEquals(spec.expectedColor, vehicle.getType().getColor())
            assertEquals(spec.expectedSpeed, vehicle.getCurrentSpeed())
            assertSame(entryRoad, vehicle.getCurrentPoint())
            assertEquals(1, vehicle.getPath().size)
            assertSame(spec.expectedPathTarget, vehicle.getPath().first())
        }
    }

    @Test
    fun vehicleArrivalWithMissingOrNonReceivingTransitionIsIgnored() = viewsTest {
        val graph = Graph()
        val source = Source(0.0, 100.0, 0, graph, 0.0, 0, mutableListOf(), 0.0)
        val sendingOnlyTransition = Transition(
            x = 0.0,
            y = 0.0,
            elevation = 0,
            graph = graph,
            isSending = true,
            fromField = "field-left",
            toField = "field-right",
            nodeId = "transition-sending-only"
        )
        val sink = Sink(100.0, 0.0, 0, "red", 0, graph)
        val level = Level(
            id = 1,
            description = "Invalid Arrival Test",
            sinks = listOf(sink),
            sources = listOf(source),
            transitions = mutableListOf(sendingOnlyTransition)
        )
        val controller = SimulationController(
            level = level,
            simulationLayer = sceneContainer().container(),
            transform = createGraphScreenTransform(graph, 800, 600),
            visualGraph = graph,
            graphSinks = listOf(sink),
            pixelsPerMeter = 4.8
        )

        controller.handleRemoteVehicleSpawn(
            remoteArrivalMessage(
                RemoteArrivalSpec("Car", 255, 0, 0, "Car", "red", 8.25, sink),
                transitionNodeId = "missing-transition"
            )
        )
        controller.handleRemoteVehicleSpawn(
            remoteArrivalMessage(
                RemoteArrivalSpec("Car", 255, 0, 0, "Car", "red", 8.25, sink),
                transitionNodeId = "transition-sending-only"
            )
        )

        assertTrue(controller.getActiveVehicles().isEmpty())
    }

    @Test
    fun vehicleArrivalWithNoRecalculatedPathIsIgnored() = viewsTest {
        val graph = Graph()
        val source = Source(0.0, 100.0, 0, graph, 0.0, 0, mutableListOf(), 0.0)
        val transition = Transition(
            x = 0.0,
            y = 0.0,
            elevation = 0,
            graph = graph,
            isSending = false,
            fromField = "field-left",
            toField = "field-right",
            nodeId = "transition-arrival"
        )
        val unreachableSink = Sink(100.0, 0.0, 0, "red", 0, graph)
        val level = Level(
            id = 1,
            description = "Unreachable Arrival Test",
            sinks = listOf(unreachableSink),
            sources = listOf(source),
            transitions = mutableListOf(transition)
        )
        val controller = SimulationController(
            level = level,
            simulationLayer = sceneContainer().container(),
            transform = createGraphScreenTransform(graph, 800, 600),
            visualGraph = graph,
            graphSinks = listOf(unreachableSink),
            pixelsPerMeter = 4.8
        )

        controller.handleRemoteVehicleSpawn(
            remoteArrivalMessage(
                RemoteArrivalSpec("Car", 255, 0, 0, "Car", "red", 8.25, unreachableSink)
            )
        )

        assertTrue(controller.getActiveVehicles().isEmpty())
    }

    @Test
    fun testTotalVehiclesArrivedCountedInResult() = viewsTest {
        // verifies that vehicles reaching their destination are counted in totalVehiclesArrived
        val levelGraph = Graph()
        val source = Source(0.0, 0.0, 0, levelGraph, 0.0, 0, mutableListOf(testType("red")), 0.0)
        val sink = Sink(1.0, 0.0, 0, "red", 0, levelGraph)
        val level = Level(1, "Test Level", listOf(sink), source)

        val visualGraph = Graph()
        val startPoint = Point(0.0, 0.0, 0, visualGraph)
        visualGraph.addPoint(startPoint)
        visualGraph.addPoint(sink)

        var result: SimpleSimulationResult? = null

        val controller = SimulationController(
            level = level,
            simulationLayer = sceneContainer().container(),
            transform = createGraphScreenTransform(visualGraph, 800, 600),
            visualGraph = visualGraph,
            pathPoints = listOf(startPoint, sink),
            pixelsPerMeter = 4.8,
            onSimulationFinished = { result = it }
        )

        controller.startSimulation()

        repeat(1000) {
            if (result != null) return@repeat
            delay(10.milliseconds)
        }

        assertNotNull(result)
        assertEquals(1, result.arrivedVehiclesCount)
    }

    @Test
    fun testSimulationDurationIsPositiveInResult() = viewsTest {
        // verifies that simulationDurationSeconds is greater than 0 after a completed simulation
        val levelGraph = Graph()
        val source = Source(0.0, 0.0, 0, levelGraph, 0.0, 0, mutableListOf(testType("red")), 0.0)
        val sink = Sink(1.0, 0.0, 0, "red", 0, levelGraph)
        val level = Level(1, "Test Level", listOf(sink), source)

        val visualGraph = Graph()
        val startPoint = Point(0.0, 0.0, 0, visualGraph)
        visualGraph.addPoint(startPoint)
        visualGraph.addPoint(sink)

        var result: SimpleSimulationResult? = null

        val controller = SimulationController(
            level = level,
            simulationLayer = sceneContainer().container(),
            transform = createGraphScreenTransform(visualGraph, 800, 600),
            visualGraph = visualGraph,
            pathPoints = listOf(startPoint, sink),
            pixelsPerMeter = 4.8,
            onSimulationFinished = { result = it }
        )

        controller.startSimulation()

        repeat(1000) {
            if (result != null) return@repeat
            delay(10.milliseconds)
        }

        assertNotNull(result)
        assertTrue(result.simulationDurationSeconds > 0)
    }
    @Test
    fun testAverageSpeedKmhIsPositiveAndWithinMaxSpeedInResult() = viewsTest {
        // verifies that averageSpeedKmh is greater than 0 and does not exceed the vehicle's max speed
        val levelGraph = Graph()
        val source = Source(0.0, 0.0, 0, levelGraph, 0.0, 0, mutableListOf(testType("red")), 0.0)
        val sink = Sink(1.0, 0.0, 0, "red", 0, levelGraph)
        val level = Level(1, "Test Level", listOf(sink), source)

        val visualGraph = Graph()
        val startPoint = Point(0.0, 0.0, 0, visualGraph)
        visualGraph.addPoint(startPoint)
        visualGraph.addPoint(sink)

        var result: SimpleSimulationResult? = null

        val controller = SimulationController(
            level = level,
            simulationLayer = sceneContainer().container(),
            transform = createGraphScreenTransform(visualGraph, 800, 600),
            visualGraph = visualGraph,
            pathPoints = listOf(startPoint, sink),
            pixelsPerMeter = 4.8,
            onSimulationFinished = { result = it }
        )

        controller.startSimulation()

        repeat(1000) {
            if (result != null) return@repeat
            delay(10.milliseconds)
        }

        assertNotNull(result)
        assertTrue(result.averageSpeedKmh > 0.0)
        assertTrue(result.averageSpeedKmh <= 150.0)
    }

    @Test
    fun congestionWarningVolumeUsesDeadlockThresholdThirds() = viewsTest {
        val levelGraph = Graph()

        val source = Source(
            0.0,
            0.0,
            0,
            levelGraph,
            0.0,
            0,
            mutableListOf<VehicleType>(),
            0.0
        )

        val level = Level(
            1,
            "Congestion warning volume test",
            emptyList(),
            source
        )

        val visualGraph = Graph()

        val simulationLayer =
            sceneContainer().container()

        val controller = SimulationController(
            level = level,
            simulationLayer = simulationLayer,
            transform = createGraphScreenTransform(
                visualGraph,
                800,
                600
            ),
            visualGraph = visualGraph
        )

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
    fun spawnIsSkippedBeforeInitialTimerElapses() = viewsTest {
        val levelGraph = Graph()
        val source = Source(
            0.0, 0.0, 0, levelGraph, 0.0, 0,
            mutableListOf(testType("blue")), 0.0
        )
        val sink = Sink(1.0, 0.0, 0, "red", 0, levelGraph)
        val level = Level(1, "Timer Gate Test", listOf(sink), source)
        val visualGraph = Graph()
        val start = Point(0.0, 0.0, 0, visualGraph)
        val end = Point(1.0, 0.0, 0, visualGraph)
        visualGraph.addPoint(start)
        visualGraph.addPoint(end)
        val controller = SimulationController(
            level = level,
            simulationLayer = sceneContainer().container(),
            transform = createGraphScreenTransform(visualGraph, 800, 600),
            visualGraph = visualGraph,
            pathPoints = listOf(start, end),
            pixelsPerMeter = 4.8
        )
        controller.startSimulation()
        delay(400.milliseconds)
        assertTrue(controller.getActiveVehicles().isEmpty())
    }

    @Test
    fun vehicleStuckTimerTriggersDeadlock() = viewsTest {
        val previousSpeed = Constants.SIMULATION_SPEED
        Constants.SIMULATION_SPEED = 10
        try {
            val graph = Graph()
            val start = Point(0.0, 0.0, 0, graph)
            val end = Point(1000.0, 0.0, 0, graph)
            graph.addPoint(start)
            graph.addPoint(end)
            val source = Source(0.0, 0.0, 0, graph, 0.0, 0,
                mutableListOf(VehicleType("Car", 4.0, "red", 0.1, 0.1, 0.1, 0.5)), 0.0)
            val level = Level(1, "Stuck Vehicle Test",
                listOf(Sink(1000.0, 0.0, 0, "red", 0, graph)), source)
            var result: SimpleSimulationResult? = null
            SimulationController(
                level = level,
                simulationLayer = sceneContainer().container(),
                transform = createGraphScreenTransform(graph, 800, 600),
                visualGraph = graph,
                pathPoints = listOf(start, end),
                onSimulationFinished = { result = it }
            ).startSimulation()
            delay(2000.milliseconds)
            assertNotNull(result)
            assertTrue(result.isDeadlocked)
        } finally {
            Constants.SIMULATION_SPEED = previousSpeed
        }
    }

}
private fun testType(color: String, timeDiff: Double = 0.5): VehicleType{
    return VehicleType(
        "Car",
        4.0,
        color,
        150.0,
        30.0,
        30.0,
        timeDiff
    )
}

private data class RemoteArrivalSpec(
    val typeName: String,
    val red: Int,
    val green: Int,
    val blue: Int,
    val expectedTypeName: String,
    val expectedColor: String,
    val expectedSpeed: Double,
    val expectedPathTarget: Point
)

private fun remoteArrivalMessage(
    spec: RemoteArrivalSpec,
    transitionNodeId: String = "transition-arrival"
): WebSocketMessage {
    return WebSocketMessage(
        type = "VEHICLE_ARRIVAL",
        transitionNodeId = transitionNodeId,
        fromFieldId = "field-left",
        toFieldId = "field-right",
        level = 0,
        vehicleProperties = remoteVehicleProperties(spec)
    )
}

private fun remoteVehicleProperties(spec: RemoteArrivalSpec): JsonObject {
    return buildJsonObject {
        put("type", spec.typeName)
        put(
            "color",
            buildJsonObject {
                put("r", spec.red)
                put("g", spec.green)
                put("b", spec.blue)
                put("a", 255)
            }
        )
        put("currentSpeed", spec.expectedSpeed)
    }
}
