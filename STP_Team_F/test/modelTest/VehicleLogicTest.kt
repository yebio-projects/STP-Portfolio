package modelTest

import model.Edge
import model.Graph
import model.Level
import model.Point
import model.RoadNetwork
import model.Sink
import model.Source
import model.Vehicle
import model.VehicleType
import utils.Constants
import kotlin.math.PI
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class VehicleLogicTest {
    // Speed is stored as km/h and converted by Vehicle to m/s by dividing by 3.6.
    // 36.0 km/h equals 10 distance units per second in these tests.
    // Acceleration is intentionally high so the vehicle reaches max speed in the first update.

    @Test
    fun vehiclePositionMatchesDrivenDistanceOnStraightEdge() {
        val graph = Graph()
        val start = Point(0.0, 0.0, 0, graph)
        val target = Point(10.0, 0.0, 0, graph)
        val level = createTestLevel(graph, "Straight Edge Test")

        val vehicle = Vehicle(
            type = testVehicleType(),
            currentPoint = start,
            color = "red",
            id = 10,
            roadNetwork = level.getRoadNetwork(),
            path = mutableListOf(target),
            initialSpeed = 10.0
        )

        vehicle.update(graphUnitsPerMeter = 60.0)

        val current = vehicle.getCurrentPosition()
        assertEquals(10.0, current.x, 0.0001)
        assertEquals(0.0, current.y, 0.0001)
        assertEquals(10.0, current.x - start.getX(), 0.0001)
    }

    @Test
    fun vehicleMovementDoesNotAddIntermediatePositionsToGraph() {
        val graph = Graph()
        val start = Point(0.0, 0.0, 0, graph)
        val target = Point(10.0, 0.0, 0, graph)
        val level = createTestLevel(graph, "Graph Mutation Test")
        val originalPoints = graph.getPoints().toList()

        val vehicle = Vehicle(
            type = testVehicleType(),
            currentPoint = start,
            color = "red",
            id = 14,
            roadNetwork = level.getRoadNetwork(),
            path = mutableListOf(target)
        )

        vehicle.update(0.5)

        assertEquals(originalPoints, graph.getPoints())
    }

    @Test
    fun vehiclePositionMatchesDrivenDistanceOnDiagonalEdge() {
        val graph = Graph()
        val start = Point(0.0, 0.0, 0, graph)
        val target = Point(6.0, 8.0, 0, graph)
        val level = createTestLevel(graph, "Diagonal Edge Test")

        val vehicle = Vehicle(
            type = testVehicleType(),
            currentPoint = start,
            color = "red",
            id = 11,
            roadNetwork = level.getRoadNetwork(),
            path = mutableListOf(target),
            initialSpeed = 10.0
        )

        vehicle.update(graphUnitsPerMeter = 15.0)

        val current = vehicle.getCurrentPosition()
        assertEquals(1.5, current.x, 0.0001)
        assertEquals(2.0, current.y, 0.0001)
        assertEquals(2.5, sqrt(current.x * current.x + current.y * current.y), 0.0001)
    }

    @Test
    fun vehicleReachesWaypoint() {
        val graph = Graph()
        val start = Point(0.0, 0.0, 0, graph)
        val target = Point(10.0, 0.0, 0, graph)
        val level = createTestLevel(graph, "Waypoint Test")

        val vehicle = Vehicle(
            type = testVehicleType(),
            currentPoint = start,
            color = "blue",
            id = 2,
            roadNetwork = level.getRoadNetwork(),
            path = mutableListOf(target),
            initialSpeed = 10.0
        )

        vehicle.update(graphUnitsPerMeter = 60.0)

        assertEquals(target, vehicle.getCurrentPoint())
    }

    @Test
    fun vehicleMovesAcrossMultipleWaypointsWithCorrectIntermediatePosition() {
        val graph = Graph()
        val start = Point(0.0, 0.0, 0, graph)
        val middle = Point(10.0, 0.0, 0, graph)
        val end = Point(10.0, 10.0, 0, graph)
        val level = createTestLevel(graph, "Multi Edge Distance Test")

        val vehicle = Vehicle(
            type = testVehicleType(),
            currentPoint = start,
            color = "red",
            id = 12,
            roadNetwork = level.getRoadNetwork(),
            path = mutableListOf(middle, end),
            initialSpeed = 10.0
        )

        vehicle.update(graphUnitsPerMeter = 60.0)

        val current = vehicle.getCurrentPosition()
        assertEquals(10.0, current.x, 0.0001)
        assertEquals(0.0, current.y, 0.0001)
        assertEquals(1, vehicle.getPath().size)
        assertEquals(end, vehicle.getPath().first())

        vehicle.update(graphUnitsPerMeter = 60.0)

        assertEquals(end, vehicle.getCurrentPoint())
        assertEquals(0, vehicle.getPath().size)
    }

    @Test
    fun vehicleDoesNotMoveWithoutPath() {
        val graph = Graph()
        val start = Point(0.0, 0.0, 0, graph)
        val level = createTestLevel(graph, "No Path Test")

        val vehicle = Vehicle(
            type = testVehicleType(),
            currentPoint = start,
            color = "yellow",
            id = 4,
            roadNetwork = level.getRoadNetwork()
        )

        vehicle.update(1.0)

        assertEquals(start, vehicle.getCurrentPoint())
        assertEquals(0.0, vehicle.getCurrentSpeed(), 0.0001)
    }

    @Test
    fun vehicleAcceleratesBeforeReachingMaxSpeed() {
        val graph = Graph()
        val start = Point(0.0, 0.0, 0, graph)
        val target = Point(100.0, 0.0, 0, graph)
        val level = createTestLevel(graph, "Acceleration Test")

        val type = testVehicleType()
        val vehicle = Vehicle(
            type = type,
            currentPoint = start,
            color = "green",
            id = 5,
            roadNetwork = level.getRoadNetwork(),
            path = mutableListOf(target)
        )

        vehicle.update()

        val expectedSpeed = type.getMaxAcceleration() / 3.6 * Constants.SIMULATION_STEP_SECONDS
        assertEquals(expectedSpeed, vehicle.getCurrentSpeed(), 0.0001)
        assertEquals(expectedSpeed * Constants.SIMULATION_STEP_SECONDS, vehicle.getCurrentPosition().x, 0.0001)
        assertEquals(0.0, vehicle.getCurrentPosition().y, 0.0001)
    }

    @Test
    fun vehicleSpeedIsCappedAtVehicleTypeMaxSpeed() {
        val graph = Graph()
        val start = Point(0.0, 0.0, 0, graph)
        val target = Point(100.0, 0.0, 0, graph)
        val level = createTestLevel(graph, "Max Speed Test")

        val vehicle = Vehicle(
            type = testVehicleType(),
            currentPoint = start,
            color = "purple",
            id = 6,
            roadNetwork = level.getRoadNetwork(),
            path = mutableListOf(target),
            initialSpeed = 10.0
        )

        vehicle.update(graphUnitsPerMeter = 60.0)

        assertEquals(10.0, vehicle.getCurrentSpeed(), 0.0001)
        assertEquals(10.0, vehicle.getCurrentPosition().x, 0.0001)
    }

    @Test
    fun vehicleSlowsSmoothlyTowardsTemporarySpeedLimit() {
        val graph = Graph()
        val start = Point(0.0, 0.0, 0, graph)
        val target = Point(100.0, 0.0, 0, graph)
        val level = createTestLevel(graph, "Temporary Speed Limit Test")

        val vehicle = Vehicle(
            type = testType(),
            currentPoint = start,
            color = "blue",
            id = 15,
            roadNetwork = level.getRoadNetwork(),
            path = mutableListOf(target),
            initialSpeed = 10.0
        )

        val brakingDeceleration = vehicle.getType().getMaxAcceleration() / 3.6
        val firstExpectedSpeed = 10.0 - brakingDeceleration * Constants.SIMULATION_STEP_SECONDS
        val firstExpectedPosition = firstExpectedSpeed * Constants.SIMULATION_STEP_SECONDS

        vehicle.update(speedLimit = 3.0)

        assertEquals(firstExpectedSpeed, vehicle.getCurrentSpeed(), 0.0001)
        assertEquals(firstExpectedPosition, vehicle.getCurrentPosition().x, 0.0001)

        val secondExpectedSpeed = firstExpectedSpeed - brakingDeceleration * Constants.SIMULATION_STEP_SECONDS
        val secondExpectedPosition = firstExpectedPosition + secondExpectedSpeed * Constants.SIMULATION_STEP_SECONDS

        vehicle.update(speedLimit = 3.0)
        assertEquals(secondExpectedSpeed, vehicle.getCurrentSpeed(), 0.0001)
        assertEquals(secondExpectedPosition, vehicle.getCurrentPosition().x, 0.0001)
    }

    @Test
    fun vehicleUsesExplicitBrakingDecelerationWhenSlowingDown() {
        val graph = Graph()
        val start = Point(0.0, 0.0, 0, graph)
        val target = Point(100.0, 0.0, 0, graph)
        val level = createTestLevel(graph, "Explicit Braking Deceleration Test")

        val vehicle = Vehicle(
            type = testType(),
            currentPoint = start,
            color = "blue",
            id = 30,
            roadNetwork = level.getRoadNetwork(),
            path = mutableListOf(target),
            initialSpeed = 10.0
        )

        vehicle.update(
            speedLimit = 3.0,
            brakingDeceleration = 2.0
        )

        val expectedSpeed = 10.0 - 2.0 * Constants.SIMULATION_STEP_SECONDS
        assertEquals(expectedSpeed, vehicle.getCurrentSpeed(), 0.0001)
        assertEquals(expectedSpeed * Constants.SIMULATION_STEP_SECONDS, vehicle.getCurrentPosition().x, 0.0001)
    }

    @Test
    fun vehicleDefaultBrakingDecelerationStillUsesVehicleAcceleration() {
        val graph = Graph()
        val start = Point(0.0, 0.0, 0, graph)
        val target = Point(100.0, 0.0, 0, graph)
        val level = createTestLevel(graph, "Default Braking Deceleration Test")

        val vehicle = Vehicle(
            type = testType(),
            currentPoint = start,
            color = "blue",
            id = 31,
            roadNetwork = level.getRoadNetwork(),
            path = mutableListOf(target),
            initialSpeed = 10.0
        )

        vehicle.update(speedLimit = 3.0)

        val brakingDeceleration = vehicle.getType().getMaxAcceleration() / 3.6
        val expectedSpeed = 10.0 - brakingDeceleration * Constants.SIMULATION_STEP_SECONDS
        assertEquals(expectedSpeed, vehicle.getCurrentSpeed(), 0.0001)
        assertEquals(expectedSpeed * Constants.SIMULATION_STEP_SECONDS, vehicle.getCurrentPosition().x, 0.0001)
    }

    @Test
    fun vehicleCanBrakeWithDecelerationFromFrictionCoefficient() {
        val graph = Graph()
        val start = Point(0.0, 0.0, 0, graph)
        val target = Point(100.0, 0.0, 0, graph)
        val level = createTestLevel(graph, "Friction Braking Test")

        val vehicle = Vehicle(
            type = testType(),
            currentPoint = start,
            color = "blue",
            id = 32,
            roadNetwork = level.getRoadNetwork(),
            path = mutableListOf(target),
            initialSpeed = 10.0
        )

        vehicle.update(
            speedLimit = 3.0,
            brakingDeceleration = Constants.WEATHER_SNOW * 9.81
        )

        val expectedSpeed = 10.0 - Constants.WEATHER_SNOW * 9.81 * Constants.SIMULATION_STEP_SECONDS
        assertEquals(expectedSpeed, vehicle.getCurrentSpeed(), 0.0001)
        assertEquals(expectedSpeed * Constants.SIMULATION_STEP_SECONDS, vehicle.getCurrentPosition().x, 0.0001)
    }

    @Test
    fun vehicleUpdatesAngleTowardsCurrentTarget() {
        val graph = Graph()
        val start = Point(0.0, 0.0, 0, graph)
        val target = Point(0.0, 10.0, 0, graph)
        val level = createTestLevel(graph, "Angle Test")

        val vehicle = Vehicle(
            type = testVehicleType(),
            currentPoint = start,
            color = "orange",
            id = 7,
            roadNetwork = level.getRoadNetwork(),
            path = mutableListOf(target)
        )

        vehicle.update(0.1)

        assertEquals(PI / 2.0, vehicle.getCurrentAngle(), 0.0001)
    }

    @Test
    fun vehicleArrivingAtSinkIncrementsReceivedCountAndLeavesRoadNetwork() {
        val graph = Graph()
        val source = Source(
            0.0, 0.0, 0, graph,0.0, 0,
            vehicleSpawnQueue = mutableListOf()
        )
        val sink = Sink(10.0, 0.0, 0, "red", 0, graph)
        val level = Level(1, "Sink Arrival Test", listOf(sink), source)

        val vehicle = Vehicle(
            type = testVehicleType(),
            currentPoint = source,
            color = "red",
            id = 8,
            roadNetwork = level.getRoadNetwork(),
            path = mutableListOf(sink),
            initialSpeed = 10.0
        )

        assertTrue(level.getRoadNetwork().getVehicles().contains(vehicle))

        vehicle.update(graphUnitsPerMeter = 60.0)

        assertEquals(sink, vehicle.getCurrentPoint())
        assertEquals(1, sink.getReceivedCount())
        assertFalse(level.getRoadNetwork().getVehicles().contains(vehicle))
    }

    @Test
    fun setRoadNetworkMovesVehicleBetweenNetworks() {
        val firstGraph = Graph()
        val secondGraph = Graph()
        val start = Point(0.0, 0.0, 0, firstGraph)
        val firstLevel = createTestLevel(firstGraph, "First Network")
        val secondLevel = createTestLevel(secondGraph, "Second Network")

        val vehicle = Vehicle(
            type = testVehicleType(),
            currentPoint = start,
            color = "white",
            id = 9,
            roadNetwork = firstLevel.getRoadNetwork()
        )

        vehicle.setRoadNetwork(secondLevel.getRoadNetwork())

        assertSame(secondLevel.getRoadNetwork(), vehicle.getRoadNetwork())
        assertFalse(firstLevel.getRoadNetwork().getVehicles().contains(vehicle))
        assertTrue(secondLevel.getRoadNetwork().getVehicles().contains(vehicle))
    }

    @Test
    fun setPointKeepsVehicleAndPointInSync() {
        val graph = Graph()
        val point = Point(5.0, 6.0, 0, graph)
        val level = createTestLevel(graph, "Point Sync Test")
        val vehicle = Vehicle(
            type = testVehicleType(),
            currentPoint = point,
            color = "black",
            id = 13,
            roadNetwork = level.getRoadNetwork()
        )

        vehicle.setPoint(point)

        assertSame(point, vehicle.getPoint())
        assertSame(vehicle, point.getVehicle())

        vehicle.setPoint(null)

        assertNull(vehicle.getPoint())
        assertNull(point.getVehicle())
    }

    @Test
    fun roadNetworkAlternatesIntersectionAccessBetweenIncomingRoads() {
        val graph = Graph()
        val west = Point(-10.0, 0.0, 0, graph)
        val north = Point(0.0, -10.0, 0, graph)
        val south = Point(0.0, 10.0, 0, graph)
        val intersection = Point(0.0, 0.0, 0, graph)
        val east = Point(10.0, 0.0, 0, graph)
        listOf(
            Edge(west, intersection, 10.0, graph),
            Edge(north, intersection, 10.0, graph),
            Edge(south, intersection, 10.0, graph),
            Edge(intersection, east, 10.0, graph)
        ).forEach { graph.addEdge(it) }
        val level = createTestLevel(graph, "Intersection Alternation Test")
        val roadNetwork = level.getRoadNetwork()
        val westVehicle = testVehicle(21, west, roadNetwork)
        val northVehicle = testVehicle(22, north, roadNetwork)
        val southVehicle = testVehicle(23, south, roadNetwork)

        roadNetwork.registerIntersectionWait(westVehicle, west, intersection)
        roadNetwork.registerIntersectionWait(northVehicle, north, intersection)
        roadNetwork.registerIntersectionWait(southVehicle, south, intersection)

        assertTrue(roadNetwork.requestIntersectionAccess(westVehicle, west, intersection, 0.0))
        roadNetwork.releaseIntersection(westVehicle, intersection, 0.0, 0.0)

        assertFalse(roadNetwork.requestIntersectionAccess(westVehicle, west, intersection, 0.0))
        assertTrue(roadNetwork.requestIntersectionAccess(northVehicle, north, intersection, 0.0))
        roadNetwork.releaseIntersection(northVehicle, intersection, 0.0, 0.0)

        assertTrue(roadNetwork.requestIntersectionAccess(southVehicle, south, intersection, 0.0))
    }

    @Test
    fun roadNetworkKeepsIntersectionBlockedDuringClearanceTime() {
        val graph = Graph()
        val west = Point(-10.0, 0.0, 0, graph)
        val north = Point(0.0, -10.0, 0, graph)
        val south = Point(0.0, 10.0, 0, graph)
        val intersection = Point(0.0, 0.0, 0, graph)
        listOf(
            Edge(west, intersection, 10.0, graph),
            Edge(north, intersection, 10.0, graph),
            Edge(south, intersection, 10.0, graph)
        ).forEach { graph.addEdge(it) }
        val level = createTestLevel(graph, "Intersection Clearance Test")
        val roadNetwork = level.getRoadNetwork()
        val westVehicle = testVehicle(24, west, roadNetwork)
        val northVehicle = testVehicle(25, north, roadNetwork)

        assertTrue(roadNetwork.requestIntersectionAccess(westVehicle, west, intersection, 0.0))
        roadNetwork.releaseIntersection(westVehicle, intersection, 0.0, 0.8)

        assertFalse(roadNetwork.requestIntersectionAccess(northVehicle, north, intersection, 0.4))
        assertTrue(roadNetwork.requestIntersectionAccess(northVehicle, north, intersection, 0.81))
    }

    @Test
    fun roadNetworkResetIntersectionStatesClearsOldClearanceTime() {
        val graph = Graph()
        val west = Point(-10.0, 0.0, 0, graph)
        val north = Point(0.0, -10.0, 0, graph)
        val south = Point(0.0, 10.0, 0, graph)
        val intersection = Point(0.0, 0.0, 0, graph)
        listOf(
            Edge(west, intersection, 10.0, graph),
            Edge(north, intersection, 10.0, graph),
            Edge(south, intersection, 10.0, graph)
        ).forEach { graph.addEdge(it) }
        val level = createTestLevel(graph, "Intersection Reset Test")
        val roadNetwork = level.getRoadNetwork()
        val westVehicle = testVehicle(30, west, roadNetwork)
        val northVehicle = testVehicle(31, north, roadNetwork)

        assertTrue(roadNetwork.requestIntersectionAccess(westVehicle, west, intersection, 10.0))
        roadNetwork.releaseIntersection(westVehicle, intersection, 10.0, 5.0)
        assertFalse(roadNetwork.requestIntersectionAccess(northVehicle, north, intersection, 0.0))

        roadNetwork.resetIntersectionStates()

        assertTrue(roadNetwork.requestIntersectionAccess(northVehicle, north, intersection, 0.0))
    }

    @Test
    fun vehicleWaitingForBlockedIntersectionStopsBeforeIntersection() {
        val graph = Graph()
        val west = Point(0.0, 0.0, 0, graph)
        val north = Point(10.0, -10.0, 0, graph)
        val south = Point(10.0, 10.0, 0, graph)
        val intersection = Point(10.0, 0.0, 0, graph)
        listOf(
            Edge(west, intersection, 10.0, graph),
            Edge(north, intersection, 10.0, graph),
            Edge(south, intersection, 10.0, graph)
        ).forEach { graph.addEdge(it) }
        val level = createTestLevel(graph, "Intersection Stop Line Test")
        val roadNetwork = level.getRoadNetwork()
        val blockingVehicle = testVehicle(26, north, roadNetwork)
        val waitingVehicle = Vehicle(
            type = testVehicleType(),
            currentPoint = west,
            color = "blue",
            id = 27,
            roadNetwork = roadNetwork,
            path = mutableListOf(intersection),
            initialSpeed = 10.0
        )

        assertTrue(roadNetwork.requestIntersectionAccess(blockingVehicle, north, intersection, 0.0))
        roadNetwork.registerIntersectionWait(waitingVehicle, west, intersection)

        waitingVehicle.update(
            graphUnitsPerMeter = 60.0,
            simulationTime = 0.0,
            intersectionStopDistance = 2.0
        )

        assertEquals(8.0, waitingVehicle.getCurrentPosition().x, 0.0001)
        assertEquals(0.0, waitingVehicle.getCurrentPosition().y, 0.0001)
        assertEquals(west, waitingVehicle.getCurrentPoint())
        assertEquals(listOf(intersection), waitingVehicle.getPath())
    }

    @Test
    fun vehicleReleasesIntersectionAfterExitDistanceBeforeNextWaypoint() {
        val graph = Graph()
        val west = Point(0.0, 0.0, 0, graph)
        val north = Point(10.0, -10.0, 0, graph)
        val south = Point(10.0, 10.0, 0, graph)
        val intersection = Point(10.0, 0.0, 0, graph)
        val east = Point(100.0, 0.0, 0, graph)
        listOf(
            Edge(west, intersection, 10.0, graph),
            Edge(north, intersection, 10.0, graph),
            Edge(south, intersection, 10.0, graph),
            Edge(intersection, east, 90.0, graph)
        ).forEach { graph.addEdge(it) }
        val level = createTestLevel(graph, "Intersection Exit Distance Test")
        val roadNetwork = level.getRoadNetwork()
        val crossingVehicle = Vehicle(
            type = testVehicleType(),
            currentPoint = west,
            color = "blue",
            id = 28,
            roadNetwork = roadNetwork,
            path = mutableListOf(intersection, east),
            initialSpeed = 10.0
        )
        val waitingVehicle = testVehicle(29, north, roadNetwork)

        crossingVehicle.update(
            graphUnitsPerMeter = 60.0,
            simulationTime = 0.0,
            intersectionExitDistance = 1.0
        )
        assertFalse(roadNetwork.requestIntersectionAccess(waitingVehicle, north, intersection, 100.0))

        crossingVehicle.update(
            graphUnitsPerMeter = 60.0,
            simulationTime = 1.0,
            intersectionExitDistance = 1.0
        )

        assertTrue(crossingVehicle.getPath().contains(east))
        assertTrue(roadNetwork.requestIntersectionAccess(waitingVehicle, north, intersection, 100.0))
    }

    @Test
    fun vehicleReleasesEarlierIntersectionWhenItOccupiesMultipleCloseIntersections() {
        val graph = Graph()
        val west = Point(-1.0, 0.0, 0, graph)
        val firstNorth = Point(0.0, -1.0, 0, graph)
        val firstSouth = Point(0.0, 1.0, 0, graph)
        val firstIntersection = Point(0.0, 0.0, 0, graph)
        val secondNorth = Point(1.0, -1.0, 0, graph)
        val secondSouth = Point(1.0, 1.0, 0, graph)
        val secondIntersection = Point(1.0, 0.0, 0, graph)
        val east = Point(10.0, 0.0, 0, graph)
        listOf(
            Edge(west, firstIntersection, 1.0, graph),
            Edge(firstNorth, firstIntersection, 1.0, graph),
            Edge(firstSouth, firstIntersection, 1.0, graph),
            Edge(firstIntersection, secondIntersection, 1.0, graph),
            Edge(secondNorth, secondIntersection, 1.0, graph),
            Edge(secondSouth, secondIntersection, 1.0, graph),
            Edge(secondIntersection, east, 9.0, graph)
        ).forEach { graph.addEdge(it) }
        val level = createTestLevel(graph, "Multiple Close Intersections Test")
        val roadNetwork = level.getRoadNetwork()
        val crossingVehicle = Vehicle(
            type = testVehicleType(),
            currentPoint = west,
            color = "blue",
            id = 33,
            roadNetwork = roadNetwork,
            path = mutableListOf(firstIntersection, secondIntersection, east),
            initialSpeed = 10.0
        )
        val waitingAtFirst = testVehicle(34, firstNorth, roadNetwork)
        val waitingAtSecond = testVehicle(35, secondNorth, roadNetwork)

        crossingVehicle.update(
            graphUnitsPerMeter = 60.0,
            simulationTime = 0.0,
            intersectionExitDistance = 0.5,
            maxTravelDistance = 2.0
        )

        assertSame(secondIntersection, crossingVehicle.getCurrentPoint())
        assertTrue(roadNetwork.requestIntersectionAccess(waitingAtFirst, firstNorth, firstIntersection, 1.0))
        assertFalse(roadNetwork.requestIntersectionAccess(waitingAtSecond, secondNorth, secondIntersection, 1.0))
    }
}

private fun testVehicleType(): VehicleType {
    return VehicleType(
        "Car",
        4.0,
        "blue",
        36.0,
        36.0,
        30.0,
        1.0
    )
}

private fun createTestLevel(graph: Graph, description: String): Level {
    val source = Source(
        0.0, 0.0, 0, graph,0.0, 0,
        vehicleSpawnQueue = mutableListOf()
    )
    val sink = Sink(20.0, 0.0, 0, "red", 0, graph)
    return Level(1, description, listOf(sink), source)
}

private fun testVehicle(id: Int, start: Point, roadNetwork: RoadNetwork): Vehicle {
    return Vehicle(
        type = testVehicleType(),
        currentPoint = start,
        color = "blue",
        id = id,
        roadNetwork = roadNetwork
    )
}
private fun testType(): VehicleType{
    return VehicleType(
        "Car",
        4.0,
        "blue",
        36.0,
        36.0,
        30.0,
        1.0
    )
}
