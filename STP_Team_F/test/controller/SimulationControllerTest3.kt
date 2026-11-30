package controller

import korlibs.korge.tests.ViewsForTesting
import korlibs.korge.time.delay
import korlibs.korge.view.Container
import korlibs.korge.view.container
import korlibs.time.milliseconds
import model.Graph
import model.Level
import model.Point
import model.Sink
import model.Source
import model.Vehicle
import model.VehicleType
import service.SimulationController
import service.renderer.GraphScreenTransform
import service.renderer.createGraphScreenTransform
import utils.Constants
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class SimulationControllerTest3 : ViewsForTesting() {

    @Test
    fun curveRadiusReturnsNullForCollinearPointsAndExpectedValuesForCurves() = viewsTest {
        val graph = Graph()
        val straight = points(graph, 0.0 to 0.0, 10.0 to 0.0, 20.0 to 0.0)
        val rightAngle = points(graph, 0.0 to 10.0, 10.0 to 10.0, 10.0 to 20.0)
        val shallow = points(graph, 0.0 to 30.0, 10.0 to 30.0, 20.0 to 35.0)
        val controller = testController(graph)

        assertNull(controller.curveRadius(straight[0], straight[1], straight[2]))

        val rightAngleRadius = assertNotNull(controller.curveRadius(rightAngle[0], rightAngle[1], rightAngle[2]))
        val shallowRadius = assertNotNull(controller.curveRadius(shallow[0], shallow[1], shallow[2]))

        assertEquals(7.0710678119, rightAngleRadius, 0.000001)
        assertTrue(shallowRadius > rightAngleRadius)
    }

    @Test
    fun graphDistanceToMetersIsInverseOfControllerGraphDistanceScale() = viewsTest {
        val graph = Graph()
        points(graph, 0.0 to 0.0, 100.0 to 0.0)
        val transform = createGraphScreenTransform(graph, 800, 600)
        val controller = testController(graph, transform = transform)

        val meters = 12.5
        val graphDistance = meters * Constants.SIMULATION_GRAPH_UNITS_PER_METER

        assertEquals(meters, controller.graphDistanceToMeters(graphDistance), 0.000001)
    }

    @Test
    fun curveSpeedLimitUsesMetersAndWeatherFriction() = viewsTest {
        val graph = Graph()
        val start = Point(0.0, 0.0, 0, graph)
        Point(10.0, 0.0, 0, graph)
        val controller = testController(graph)
        val vehicle = Vehicle(
            type = testType("blue"),
            currentPoint = start,
            color = "blue",
            id = 1,
            roadNetwork = testLevel(Graph()).getRoadNetwork()
        )
        val previousMu = Constants.mu

        try {
            Constants.mu = Constants.WEATHER_SUN
            val smallRadiusLimit = controller.curveSpeedLimit(vehicle, radius = 10.0)
            val largeRadiusLimit = controller.curveSpeedLimit(vehicle, radius = 10_000.0)
            val sunLimit = controller.curveSpeedLimit(vehicle, radius = 20.0)

            Constants.mu = Constants.WEATHER_SNOW
            val snowLimit = controller.curveSpeedLimit(vehicle, radius = 20.0)

            assertTrue(smallRadiusLimit < testType("blue").getMaxSpeed() / 3.6)
            assertEquals(testType("blue").getMaxSpeed() / 3.6, largeRadiusLimit, 0.000001)
            assertTrue(snowLimit < sunLimit)
        } finally {
            Constants.mu = previousMu
        }
    }

    @Test
    fun curveKeysForRouteFiltersStraightSegmentsAndKeepsDirectionSpecificTriples() = viewsTest {
        val graph = Graph()
        val route = points(
            graph,
            0.0 to 0.0,
            10.0 to 0.0,
            10.0 to 10.0,
            20.0 to 10.0,
            20.0 to 20.0
        )
        val straightRoute = points(graph, 0.0 to 30.0, 10.0 to 30.0, 20.0 to 30.0)
        val alternatePrevious = Point(20.0, 0.0, 0, graph)
        val controller = testController(graph)

        val curveKeys = controller.curveKeysForRoute(route)
        val sameCurrentDifferentIncoming = controller.curveKeysForRoute(
            listOf(alternatePrevious, route[1], route[2])
        )

        assertEquals(3, curveKeys.size)
        assertTrue(controller.curveKeysForRoute(straightRoute).isEmpty())
        assertSame(route[1], curveKeys.first().current)
        assertSame(route[1], sameCurrentDifferentIncoming.single().current)
        assertTrue(curveKeys.first() != sameCurrentDifferentIncoming.single())
    }

    @Test
    fun fullRouteIncludingStartProducesFirstCurveKey() = viewsTest {
        val graph = Graph()
        val fullRoute = points(graph, 0.0 to 0.0, 10.0 to 0.0, 10.0 to 10.0)
        val controller = testController(graph)

        val key = controller.curveKeysForRoute(fullRoute).single()

        assertSame(fullRoute[0], key.previous)
        assertSame(fullRoute[1], key.current)
        assertSame(fullRoute[2], key.next)
    }

    @Test
    fun distanceAlongRouteToPointSumsConnectedRouteSegments() = viewsTest {
        val graph = Graph()
        val route = points(graph, 0.0 to 0.0, 3.0 to 4.0, 6.0 to 8.0)
        val offRoute = Point(100.0, 100.0, 0, graph)
        val controller = testController(graph)
        val vehicle = Vehicle(
            type = testType("blue"),
            currentPoint = route[0],
            color = "blue",
            id = 2,
            roadNetwork = testLevel(Graph()).getRoadNetwork(),
            path = mutableListOf(route[1], route[2])
        )

        assertEquals(0.0, controller.distanceAlongRouteToPoint(vehicle, route[0]) ?: -1.0, 0.000001)
        assertEquals(5.0, controller.distanceAlongRouteToPoint(vehicle, route[1]) ?: -1.0, 0.000001)
        assertEquals(10.0, controller.distanceAlongRouteToPoint(vehicle, route[2]) ?: -1.0, 0.000001)
        assertNull(controller.distanceAlongRouteToPoint(vehicle, offRoute))
    }

    @Test
    fun curveKeysAreAssignedOnSpawnAndRemovedWithVehicle() = viewsTest {
        val graph = Graph()
        val route = points(graph, 0.0 to 0.0, 10.0 to 0.0, 10.0 to 10.0)
        val source = Source(0.0, 0.0, 0, graph,0.0,  0, mutableListOf(testType("blue")), 0.0)
        val controller = spawningController(graph, source, route)

        controller.startSimulation()
        delay(1300.milliseconds)

        val vehicle = controller.getActiveVehicles().first()
        assertTrue(controller.hasCurveKeysForVehicle(vehicle.getId()))
        assertEquals(1, controller.curveKeyCountForVehicle(vehicle.getId()))

        controller.removeVehicle(vehicle)

        assertFalse(controller.hasCurveKeysForVehicle(vehicle.getId()))
    }

    @Test
    fun stopSimulationClearsAssignedCurveKeys() = viewsTest {
        val graph = Graph()
        val route = points(graph, 0.0 to 0.0, 10.0 to 0.0, 10.0 to 10.0)
        val source = Source(0.0, 0.0, 0, graph,0.0,  0, mutableListOf(testType("blue")), 0.0)
        val controller = spawningController(graph, source, route)

        controller.startSimulation()
        delay(1300.milliseconds)

        val vehicleId = controller.getActiveVehicles().first().getId()
        assertTrue(controller.hasCurveKeysForVehicle(vehicleId))

        controller.stopSimulation()

        assertFalse(controller.hasCurveKeysForVehicle(vehicleId))
    }

    @Test
    fun vehicleBrakesForCurveAndAcceleratesAfterPassingIt() = viewsTest {
        val previousMu = Constants.mu
        Constants.mu = Constants.WEATHER_SUN
        try {
            val graph = Graph()
            val route = points(graph, 0.0 to 0.0, 50.0 to 0.0, 50.0 to 1.0, 300.0 to 1.0)
            val source = Source(
                0.0,
                0.0,
                0,
                graph,
                0.0,
                0,
                mutableListOf(testType("blue")),
                0.0
            )
            val controller = spawningController(graph, source, route)
            val curveRadiusMeters = controller.graphDistanceToMeters(
                assertNotNull(controller.curveRadius(route[0], route[1], route[2]))
            )
            val curveLimit = controller.curveSpeedLimit(
                Vehicle(
                    type = testType("blue"),
                    currentPoint = route[0],
                    color = "blue",
                    id = 99,
                    roadNetwork = testLevel(Graph()).getRoadNetwork()
                ),
                curveRadiusMeters
            )

            controller.startSimulation()

            var maxBeforeCurve = 0.0
            var minAtCurve = Double.MAX_VALUE
            var maxAfterCurve = 0.0

            repeat(90) {
                delay(100.milliseconds)
                val vehicle = controller.getActiveVehicles().firstOrNull() ?: return@repeat
                val position = vehicle.getCurrentPosition()
                val speed = vehicle.getCurrentSpeed()

                if (position.x < 45.0) {
                    maxBeforeCurve = maxOf(maxBeforeCurve, speed)
                }
                if (position.x in 45.0..55.0 && position.y <= 1.1) {
                    minAtCurve = minOf(minAtCurve, speed)
                }
                if (position.x > 80.0) {
                    maxAfterCurve = maxOf(maxAfterCurve, speed)
                }
            }

            controller.stopSimulation()

            assertTrue(minAtCurve < Double.MAX_VALUE)
            assertTrue(maxBeforeCurve > minAtCurve)
            assertTrue(minAtCurve <= curveLimit + 4.0)
            assertTrue(maxAfterCurve > minAtCurve)
        } finally {
            Constants.mu = previousMu
        }
    }

    private fun testController(
        graph: Graph,
        transform: GraphScreenTransform = createGraphScreenTransform(graph, 800, 600)
    ): SimulationController {
        val simulationLayer = views.stage.container()
        return SimulationController(
            level = testLevel(Graph()),
            simulationLayer = simulationLayer,
            transform = transform,
            visualGraph = graph,
            pixelsPerMeter = TEST_PIXELS_PER_METER
        )
    }

    private fun spawningController(graph: Graph, source: Source, route: List<Point>): SimulationController {
        val level = Level(
            id = 1,
            description = "Curve Spawn Test",
            sinks = listOf(Sink(500.0, 0.0, 0, "blue", 0, source.getGraph())),
            source = source
        )
        val simulationLayer: Container = views.stage.container()
        return SimulationController(
            level = level,
            simulationLayer = simulationLayer,
            transform = createGraphScreenTransform(graph, 800, 600),
            visualGraph = graph,
            sourcePathsByColor = mapOf(source to mapOf("blue" to route)),
            pixelsPerMeter = TEST_PIXELS_PER_METER
        )
    }
}

private const val TEST_PIXELS_PER_METER = 4.8

private fun points(graph: Graph, vararg coordinates: Pair<Double, Double>): List<Point> {
    return coordinates.map { (x, y) -> Point(x, y, 0, graph) }
}

private fun testLevel(graph: Graph): Level {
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
    val sink = Sink(100.0, 0.0, 0, "blue", 0, graph)
    return Level(1, "Test Level", listOf(sink), source)
}

private fun testType(color: String): VehicleType{
    return VehicleType(
        "Car",
        4.0,
        color,
        150.0,
        36.0,
        30.0,
        1.0
    )
}
