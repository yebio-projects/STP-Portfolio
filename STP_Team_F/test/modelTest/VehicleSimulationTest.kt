package modelTest

import model.Graph
import model.Level
import model.Point
import model.Sink
import model.Source
import model.Vehicle
import model.VehicleType
import kotlin.math.PI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class VehicleSimulationTest {

    private fun testLevel(graph: Graph): Level {
        val testSource = Source(
            0.0, 0.0, 0, graph, 0.0, 1,
            vehicleSpawnQueue = mutableListOf()
        )
        val testSink = Sink(100.0, 0.0, 0, "red", 0, graph)
        return Level(1, "Test Level", listOf(testSink), testSource)
    }

    @Test
    fun vehicleRotatesToEast() {
        val graph = Graph()
        val start = Point(0.0, 0.0, 0, graph)
        val targetEast = Point(10.0, 0.0, 0, graph)
        val level = testLevel(graph)
        val type = testTypeCar()


        val vehicle = Vehicle(
            type = type,
            currentPoint = start,
            color = "red",
            id = 1,
            roadNetwork = level.getRoadNetwork(),
            path = mutableListOf(targetEast)
        )

        vehicle.update(0.1)
        assertEquals(0.0, vehicle.getCurrentAngle(), 0.001)
    }

    @Test
    fun vehicleRotatesToSouth() {
        val graph = Graph()
        val start = Point(0.0, 0.0, 0, graph)
        val targetSouth = Point(0.0, 10.0, 0, graph)

        val level = testLevel(graph)
        val type = testTypeCar()

        val vehicle = Vehicle(
            type = type,
            currentPoint = start,
            color = "blue",
            id = 2,
            roadNetwork = level.getRoadNetwork(),
            path = mutableListOf(targetSouth)
        )

        vehicle.update(0.1)
        assertEquals(PI / 2, vehicle.getCurrentAngle(), 0.001)
    }

    // test, if correct acceleration
    @Test
    fun vehicleAcceleratesCorrectly() {
        val graph = Graph()
        val start = Point(0.0, 0.0, 0, graph)
        val target = Point(100.0, 0.0, 0, graph)
        val level = testLevel(graph)
        val type = testTypeCar()

        val vehicle = Vehicle(
            type = type,
            currentPoint = start,
            color = "green",
            id = 3,
            roadNetwork = level.getRoadNetwork(),
            path = mutableListOf(target)
        )

        assertEquals(0.0, vehicle.getCurrentSpeed(), 0.001)

        repeat(60) { vehicle.update() }
        assertEquals(10.0, vehicle.getCurrentSpeed(), 0.001)

        repeat(90) { vehicle.update() }
        assertEquals(25.0, vehicle.getCurrentSpeed(), 0.001)
    }

    @Test
    fun vehicleStartsWithConfiguredInitialSpeed() {
        val graph = Graph()
        val start = Point(0.0, 0.0, 0, graph)
        val level = testLevel(graph)
        val type = VehicleType(
            name = "Car",
            length = 4.0,
            color = "blue",
            maxSpeed = 100.0,
            maxAcceleration = 10.0,
            startSpeed = 36.0,
            timeDiff = 1.0
        )

        val vehicle = Vehicle(
            type = type,
            currentPoint = start,
            color = "blue",
            id = 4,
            roadNetwork = level.getRoadNetwork(),
            initialSpeed = type.getStartSpeed() / 3.6
        )

        assertEquals(10.0, vehicle.getCurrentSpeed(), 0.001)
    }

    @Test
    fun spawnSpeedUsesConfiguredStartSpeedWhenItIsWithinTheLimit() {
        val type = VehicleType(
            name = "Car",
            length = 4.0,
            color = "blue",
            maxSpeed = 100.0,
            maxAcceleration = 10.0,
            startSpeed = 70.0,
            timeDiff = 1.0
        )

        assertEquals(70.0, type.getSpawnSpeed(), 0.0001)
    }

    @Test
    fun spawnSpeedIsCappedAtMaxSpeed() {
        val type = VehicleType(
            name = "Car",
            length = 4.0,
            color = "red",
            maxSpeed = 50.0,
            maxAcceleration = 10.0,
            startSpeed = 70.0,
            timeDiff = 1.0
        )

        assertEquals(50.0, type.getSpawnSpeed(), 0.0001)
    }

    @Test
    fun vehicleMaxSpeedTest() {
        val graph = Graph()
        val start = Point(0.0, 0.0, 0, graph)
        val target = Point(1000.0, 0.0, 0, graph)
        val level = testLevel(graph)

        val type = testTypeCar()
        val vehicle = Vehicle(type, start, "red", 1, level.getRoadNetwork(), mutableListOf(target))

        repeat(150) { vehicle.update() }

        val maxSpeedMs = 90.0 / 3.6
        assertEquals(maxSpeedMs, vehicle.getCurrentSpeed(), 0.001)
    }

    // test, if vehicle turns correctly in 190 degrees
    @Test
    fun vehicleUTurnTest() {
        val graph = Graph()
        val start = Point(10.0, 0.0, 0, graph)
        val targetWest = Point(0.0, 0.0, 0, graph)

        val level = testLevel(graph)
        val type = testTypeCar()
        val vehicle = Vehicle(type, start, "red", 1, level.getRoadNetwork(), mutableListOf(targetWest))

        vehicle.update(0.1)

        assertEquals(PI, vehicle.getCurrentAngle(), 0.001)
    }

    // test, if vehicle reaches path end
    @Test
    fun vehicleReachesPathEnd() {
        val graph = Graph()
        val start = Point(0.0, 0.0, 0, graph)
        val target = Point(10.0, 0.0, 0, graph)

        val level = testLevel(graph)
        val type = testTypeCar()
        val vehicle = Vehicle(
            type = type,
            currentPoint = start,
            color = "red",
            id = 1,
            roadNetwork = level.getRoadNetwork(),
            path = mutableListOf(target),
            initialSpeed = 10.0
        )

        vehicle.update(graphUnitsPerMeter = 60.0)

        assertEquals(target.getX(), vehicle.getCurrentPoint().getX(), 0.001)
        assertTrue(vehicle.getPath().isEmpty())
    }

    // test, if vehicle length is correct
    @Test
    fun vehicleLengthConsistencyTest() {
        val type = testTypeTruck()

        assertEquals(8.0, type.getLength(), 0.001)
    }

    // Tests whether the vehicle reaches maximum speed
    @Test
    fun simulationFinishedCountTest() {
        val graph = Graph()
        val source = Source(
            0.0, 0.0, 0, graph,0.0, 5,
            vehicleSpawnQueue = mutableListOf()
        )
        val sink = Sink(100.0, 0.0, 0, "blue", 0, graph)

        source.setSpawnCount(5)
        sink.setReceivedCount(5)

        val isFinished = source.getSpawnCount() == sink.getReceivedCount()

        assertTrue(isFinished)
    }
}

private fun testTypeCar(): VehicleType {
    return VehicleType(
        "Car",
        4.0,
        "blue",
        90.0,
        36.0,
        30.0,
        1.0
    )
}

private fun testTypeTruck(): VehicleType{
    return VehicleType(
        "Truck",
        8.0,
        "blue",
        30.0,
        4.0,
        30.0,
        1.0
    )
}
