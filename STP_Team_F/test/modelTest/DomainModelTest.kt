package modelTest

import model.Edge
import model.Graph
import model.Level
import model.Point
import model.Sink
import model.Source
import model.Vehicle
import model.VehicleType
import service.renderer.GraphScreenTransform
import service.renderer.createGraphScreenTransformForLevel
import service.renderer.extendRoadDeadEndsToLevelEndpoints
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class DomainModelTest {

    private fun createTestLevel(
        id: Int,
        description: String,
        graph: Graph = Graph()
    ): Level {
        return Level(
            id = id,
            description = description,
            sinks = listOf(Sink(
                x = 100.0,
                y = 100.0,
                elevation = 0,
                color = "red",
                receivedCount = 0,
                graph = graph
            )),
            source = Source(
                x = 0.0,
                y = 0.0,
                elevation = 0,
                direction = 0.0,
                spawnCount = 0,
                graph = graph,
                vehicleSpawnQueue = mutableListOf()
            )
        )
    }

    @Test
    fun levelTest() {
        // Create a source with its own graph so the level can adopt that graph.
        val graph = Graph()
        val source = Source(
            x = 0.0,
            y = 0.0,
            elevation = 0,
            direction = 90.0,
            spawnCount = 0,
            graph = graph,
            vehicleSpawnQueue = mutableListOf()
        )
        // Create sink
        val sink = Sink(
            1.0,
            2.0,
            0,
            "green",
            0,
            graph
        )

        // Create one level with endpoints.
        val levelWithEndpoints = Level(
            id = 1,
            description = "A test level",
            sinks = listOf(sink),
            source = source
        )
        // Create a level with sink and source
        val levelWithSourceAndSink = Level(
            id = 2,
            description = "Level with source",
            sinks = listOf(sink),
            source = source
        )

        // Check the simple level values and its ownership relation to RoadNetwork.
        assertEquals(1, levelWithEndpoints.getId())
        assertEquals("A test level", levelWithEndpoints.getDescription())
        assertSame(sink, levelWithEndpoints.getSinks().first())
        assertSame(source, levelWithEndpoints.getSource())

        // Check that a level with a source and a sink connects its RoadNetwork to the source graph.
        assertSame(source, levelWithSourceAndSink.getSource())
        assertSame(sink, levelWithSourceAndSink.getSinks().first())
        assertSame(graph, levelWithSourceAndSink.getRoadNetwork().getGraph())
        assertSame(levelWithSourceAndSink.getRoadNetwork(), graph.getRoadNetwork())
    }

    @Test
    fun roadNetworkTest() {
        // Create two levels and two graphs to test graph reassignment.
        val graph = Graph()
        val secondGraph = Graph()
        val firstLevel = createTestLevel(
            id = 3,
            description = "First level"
        )
        val secondLevel = createTestLevel(
            id = 5,
            description = "Second level"
        )

        // Assign the same graph to a second RoadNetwork.
        firstLevel.getRoadNetwork().setGraph(graph)
        secondLevel.getRoadNetwork().setGraph(graph)

        // Check that the graph is moved from the old RoadNetwork to the new RoadNetwork.
        assertNull(firstLevel.getRoadNetwork().getGraph())
        assertSame(graph, secondLevel.getRoadNetwork().getGraph())
        assertSame(secondLevel.getRoadNetwork(), graph.getRoadNetwork())


        // Check that removeVehicle updates the stored vehicle list.
        val vehicle = Vehicle(
            type = testType("blue"),
            currentPoint = Point(0.0, 0.0, 0, secondGraph),
            color = "black",
            id = 99,
            roadNetwork = secondLevel.getRoadNetwork()
        )

        assertEquals(listOf(vehicle), secondLevel.getRoadNetwork().getVehicles())

        secondLevel.getRoadNetwork().removeVehicle(vehicle)

        assertEquals(emptyList(), secondLevel.getRoadNetwork().getVehicles())
    }

    @Test
    fun graphTest() {
        // Create a graph with two points and one edge.
        val graph = Graph()
        val level = createTestLevel(
            id = 6,
            description = "Level with graph"
        )
        val otherLevel = createTestLevel(
            id = 7,
            description = "Other level with graph"
        )
        val start = Point(0.0, 0.0, 0, graph)
        val end = Point(10.0, 0.0, 0, graph)
        val edge = Edge(
            startPoint = start,
            endPoint = end,
            weight = 10.0,
            graph = graph
        )
        val secondEnd = Point(0.0, 0.0, 0, graph)
        val secondEdge = Edge(
            startPoint = end,
            endPoint = secondEnd,
            weight = 10.0,
            graph = graph
        )

        // Add the point and edge, then move the graph between two RoadNetworks.
        graph.addPoint(start)
        graph.addEdge(edge)
        graph.setRoadNetwork(level.getRoadNetwork())
        graph.setRoadNetwork(otherLevel.getRoadNetwork())

        // Check that the graph stores the edge and both edge endpoints.
        assertEquals(listOf(edge), graph.getEdges())
        assertTrue(graph.getPoints().contains(start))
        assertTrue(graph.getPoints().contains(end))


        // Check that changing the RoadNetwork updates both sides of the association.
        assertNull(level.getRoadNetwork().getGraph())
        assertSame(graph, otherLevel.getRoadNetwork().getGraph())
        assertSame(otherLevel.getRoadNetwork(), graph.getRoadNetwork())

        // Check that removing an edge updates the graph edge list. No other edges so points should be empty.
        graph.removeEdge(edge)
        assertFalse(graph.getEdges().contains(edge))
        assertFalse(graph.getPoints().contains(start))
        assertFalse(graph.getPoints().contains(end))

        // One edge remains, so only the secondEnd Point should be removed.
        graph.addEdge(edge)
        graph.addEdge(secondEdge)
        graph.removeEdge(secondEdge)
        assertTrue(graph.getPoints().contains(start))
        assertTrue(graph.getPoints().contains(end))
        assertFalse(graph.getPoints().contains(secondEnd))

        // One edge remains, so only the start Point should be removed.
        graph.addEdge(secondEdge)
        graph.removeEdge(edge)
        assertFalse(graph.getEdges().contains(edge))
        assertFalse(graph.getPoints().contains(start))
        assertTrue(graph.getPoints().contains(end))
        assertTrue(graph.getPoints().contains(secondEnd))
        assertTrue(graph.getEdges().contains(secondEdge))

    }

    @Test
    fun graphNormalizeIntersectionsCollapsesCrossingCluster() {
        val graph = Graph()
        val north = Point(10.0, 0.0, 0, graph)
        val east = Point(20.0, 10.0, 0, graph)
        val south = Point(10.0, 20.0, 0, graph)
        val west = Point(0.0, 10.0, 0, graph)
        val centerA = Point(8.5, 10.0, 0, graph)
        val centerB = Point(9.0, 10.0, 0, graph)

        listOf(
            Edge(north, centerA, 10.0, graph),
            Edge(centerA, west, 10.0, graph),
            Edge(centerA, centerB, 0.6, graph),
            Edge(centerB, east, 10.0, graph),
            Edge(centerB, south, 10.0, graph)
        ).forEach { graph.addEdge(it) }

        graph.normalizeIntersections(kernelSize = 1.0)

        val roadPoints = graph.getPoints().filter { it !is Source && it !is Sink }
        val crossing = roadPoints.first { point ->
            point !== north && point !== east && point !== south && point !== west
        }

        assertEquals(5, roadPoints.size)
        assertEquals(10.0, crossing.getX(), 0.0001)
        assertEquals(10.0, crossing.getY(), 0.0001)
        assertEquals(4, graph.getEdges().count {
            it.getStartPoint() === crossing || it.getEndPoint() === crossing
        })
        assertTrue(graph.getEdges().none {
            it.getStartPoint() === centerA || it.getEndPoint() === centerA ||
                it.getStartPoint() === centerB || it.getEndPoint() === centerB
        })
    }

    @Test
    fun graphNormalizeIntersectionsKeepsNormalRoadCluster() {
        val graph = Graph()
        val start = Point(0.0, 0.0, 0, graph)
        val middleA = Point(10.0, 0.0, 0, graph)
        val middleB = Point(10.5, 0.0, 0, graph)
        val end = Point(20.0, 0.0, 0, graph)

        listOf(
            Edge(start, middleA, 10.0, graph),
            Edge(middleA, middleB, 0.5, graph),
            Edge(middleB, end, 9.5, graph)
        ).forEach { graph.addEdge(it) }

        graph.normalizeIntersections(kernelSize = 1.0)

        assertTrue(graph.getPoints().contains(middleA))
        assertTrue(graph.getPoints().contains(middleB))
        assertEquals(3, graph.getEdges().size)
    }

    @Test
    fun getBestPathTest() {
        val graph = Graph()
        val source = Source(
            x = 0.0,
            y = 0.0,
            direction = 0.0,
            spawnCount = 0,
            elevation = 0,
            graph = graph,
            vehicleSpawnQueue = mutableListOf()
        )
        val start = Point(1.0, 0.0, 0, graph)
        val shortMiddle = Point(2.0, 0.0, 0, graph)
        val nearestSinkPoint = Point(3.0, 0.0, 0, graph)
        val longMiddle = Point(1.0, 1.0, 0, graph)
        val otherSinkPoint = Point(3.0, 1.0, 0, graph)
        val deadEnd = Point(1.0, -1.0, 0, graph)
        val sinkA = Sink(3.2, 0.0, 0, "red", 0, graph)
        val sinkB = Sink(3.2, 1.0, 0, "blue", 0, graph)

        val edges = listOf(
            Edge(source, start, 1.0, graph),
            Edge(start, shortMiddle, 1.0, graph),
            Edge(shortMiddle, nearestSinkPoint, 1.0, graph),
            Edge(start, longMiddle, 5.0, graph),
            Edge(longMiddle, otherSinkPoint, 5.0, graph),
            Edge(start, deadEnd, 0.1, graph)
        )

        edges.forEach { graph.addEdge(it) }

        val path = graph.getBestPath(source, listOf(sinkA, sinkB))

        assertEquals(6, graph.getEdges().size)
        assertEquals(listOf(start, shortMiddle, nearestSinkPoint), path)
    }

    @Test
    fun getBestPathDirectionTest() {
        val graph = Graph()
        val source = Source(
            x = 0.0,
            y = 0.0,
            direction = 0.0,
            spawnCount = 0,
            graph = graph,
            elevation = 0,
            vehicleSpawnQueue = mutableListOf()
        )
        val start = Point(0.5, 0.0, 0, graph)
        val sink = Sink(2.5, 0.0, 0, "red", 0, graph)
        val validWaypoint = Point(1.0, 1.0, 0, graph)
        val target = Point(2.0, 0.0, 0, graph)
        val invalidWaypoint = Point(1.0, -1.0, 0, graph)
        val sinks = listOf(sink)

        // Valid but longer path: start -> validWaypoint -> target
        val edge1 = Edge(start, validWaypoint, 10.0, graph)
        val edge2 = Edge(validWaypoint, target, 10.0, graph)

        // Invalid but shorter path: start -> invalidWaypoint <- target
        // The edge from target to invalidWaypoint means we would have to travel backwards from invalidWaypoint to target.
        val edge3 = Edge(start, invalidWaypoint, 1.0, graph)
        val edge4 = Edge(target, invalidWaypoint, 1.0, graph)

        listOf(edge1, edge2, edge3, edge4).forEach { graph.addEdge(it) }

        val path = graph.getBestPath(source, sinks)

        // Path should take the longer route to respect edge direction
        assertEquals(listOf(start, validWaypoint, target), path)
    }

    @Test
    fun orientEdgesFromMultipleSourcesAndSinksKeepsCrossingReachable() {
        val graph = Graph()
        val leftRoad = Point(0.0, 1.0, 0, graph)
        val bottomRoad = Point(1.0, 0.0, 0, graph)
        val crossing = Point(1.0, 1.0, 0, graph)
        val rightRoad = Point(2.0, 1.0, 0, graph)
        val topRoad = Point(1.0, 2.0, 0, graph)

        val leftSource = Source(
            x = -0.2,
            y = 1.0,
            elevation = 0,
            direction = 0.0,
            spawnCount = 0,
            vehicleSpawnQueue = mutableListOf(testType("red")),
            graph = graph
        )
        val bottomSource = Source(
            x = 1.0,
            y = -0.2,
            elevation = 0,
            direction = 270.0,
            spawnCount = 0,
            vehicleSpawnQueue = mutableListOf(testType("blue")),
            graph = graph
        )
        val rightSink = Sink(2.2, 1.0, 0, "red", 0, graph)
        val topSink = Sink(1.0, 2.2, 0, "blue", 0, graph)

        val leftArm = Edge(crossing, leftRoad, 1.0, graph)
        val bottomArm = Edge(crossing, bottomRoad, 1.0, graph)
        val rightArm = Edge(rightRoad, crossing, 1.0, graph)
        val topArm = Edge(topRoad, crossing, 1.0, graph)
        listOf(leftArm, bottomArm, rightArm, topArm).forEach { graph.addEdge(it) }

        graph.orientEdgesFromSources(listOf(leftSource, bottomSource), listOf(rightSink, topSink))

        assertSame(leftRoad, leftArm.getStartPoint())
        assertSame(crossing, leftArm.getEndPoint())
        assertSame(bottomRoad, bottomArm.getStartPoint())
        assertSame(crossing, bottomArm.getEndPoint())
        assertSame(crossing, rightArm.getStartPoint())
        assertSame(rightRoad, rightArm.getEndPoint())
        assertSame(crossing, topArm.getStartPoint())
        assertSame(topRoad, topArm.getEndPoint())
        assertEquals(listOf(leftRoad, crossing, rightRoad), graph.getBestPath(leftSource, listOf(rightSink)))
        assertEquals(listOf(bottomRoad, crossing, topRoad), graph.getBestPath(bottomSource, listOf(topSink)))
    }

    @Test
    fun endpointsCloseToRoadRequiresEverySourceAndSinkNearRoadPoint() {
        val graph = Graph()
        val source = Source(
            x = 0.0,
            y = 0.0,
            direction = 0.0,
            spawnCount = 0,
            graph = graph,
            elevation = 0,
            vehicleSpawnQueue = mutableListOf()
        )
        val nearSink = Sink(10.0, 0.0, 0, "red", 0, graph)
        val farSink = Sink(100.0, 0.0, 0, "red", 0, graph)

        Point(1.0, 0.0, 0, graph)
        Point(11.0, 0.0, 0, graph)

        assertTrue(graph.areEndpointsCloseToRoad(listOf(source), listOf(nearSink), maxDistance = 2.0))
        assertFalse(graph.areEndpointsCloseToRoad(listOf(source), listOf(nearSink, farSink), maxDistance = 2.0))
    }

    @Test
    fun endpointAlignmentRequiresDirectionToMatchNearestRoadPoint() {
        val graph = Graph()
        val source = Source(
            x = 0.0,
            y = 1.0,
            direction = 0.0,
            spawnCount = 0,
            graph = graph,
            elevation = 0,
            vehicleSpawnQueue = mutableListOf()
        )
        val sink = Sink(10.0, 1.0, 0, "red", 0, graph)

        val roadStart = Point(1.0, 0.0, 0, graph)
        val roadEnd = Point(9.0, 0.0, 0, graph)
        graph.addEdge(Edge(roadStart, roadEnd, 8.0, graph))

        assertTrue(graph.isEndpointCloseToRoadAndAligned(source, directionDegrees = 0.0, maxDistance = 2.0, maxAngleDifferenceDegrees = 10.0))
        assertFalse(graph.isEndpointCloseToRoadAndAligned(source, directionDegrees = 90.0, maxDistance = 2.0, maxAngleDifferenceDegrees = 10.0))
        assertTrue(graph.isEndpointCloseToRoadAndAligned(sink, directionDegrees = 0.0, maxDistance = 2.0, maxAngleDifferenceDegrees = 10.0))
    }

    @Test
    fun extendRoadDeadEndsToLevelEndpointsConnectsNearbySourceAndSink() {
        val endpointGraph = Graph()
        val source = Source(
            x = 0.0,
            y = 0.0,
            direction = 0.0,
            spawnCount = 0,
            graph = endpointGraph,
            elevation = 0,
            vehicleSpawnQueue = mutableListOf(),
            screenX = 0.0,
            screenY = 0.0
        )
        val sink = Sink(0.0, 0.0, 0, "red", 0, endpointGraph, screenX = 100.0, screenY = 0.0)
        val level = Level(1, "Endpoint extension", listOf(sink), source)

        val roadGraph = Graph()
        val roadStart = Point(4.0, 0.0, 0, roadGraph)
        val roadEnd = Point(96.0, 0.0, 0, roadGraph)
        roadGraph.addEdge(Edge(roadStart, roadEnd, roadStart.distanceTo(roadEnd), roadGraph))

        val transform = GraphScreenTransform(
            minX = 0.0,
            minY = 0.0,
            scale = 1.0,
            offsetX = 0.0,
            offsetY = 0.0
        )

        extendRoadDeadEndsToLevelEndpoints(level, roadGraph, transform, maxScreenDistance = 5.0)

        assertTrue(roadGraph.getPoints().any { it.getX() == 0.0 && it.getY() == 0.0 })
        assertTrue(roadGraph.getPoints().any { it.getX() == 100.0 && it.getY() == 0.0 })
        assertEquals(3, roadGraph.getEdges().size)
    }

    @Test
    fun tableCoordinateGraphsUseFixedTableTransformWhenLoaded() {
        val graph = Graph()
        val start = Point(0.0, 25.0, 0, graph)
        val end = Point(90.0, 25.0, 0, graph)
        graph.addEdge(Edge(start, end, start.distanceTo(end), graph))

        val transform = createGraphScreenTransformForLevel(graph, width = 1080, height = 600)

        assertEquals(0.0, transform.screenX(0.0))
        assertEquals(1080.0, transform.screenX(90.0))
        assertEquals(300.0, transform.screenY(25.0))
    }

    @Test
    fun vehicleTest() {
        // Create two RoadNetworks and one vehicle that starts in the first RoadNetwork.
        val level = createTestLevel(
            id = 8,
            description = "Level with vehicle"
        )
        val secondLevel = createTestLevel(
            id = 9,
            description = "Second level with vehicle"
        )
        val graph = Graph()
        val vehicleType = testType("blue")
        val targetPoint = Point(10.0, 10.0, 0, graph)
        val vehicle = Vehicle(
            type = vehicleType,
            currentPoint = Point(0.0, 0.0, 0, graph),
            color = "blue",
            id = 1,
            roadNetwork = level.getRoadNetwork(),
            path = mutableListOf(targetPoint)
        )
        val currentPoint = vehicle.getCurrentPoint()
        val newPoint = Point(5.0, 5.0, 0, graph)
        val newCurrentPoint = Point(2.0, 2.0, 0, graph)

        // Move the vehicle from one point to another and into another RoadNetwork.
        vehicle.setPoint(currentPoint)
        vehicle.setPoint(newPoint)
        vehicle.setCurrentPoint(newCurrentPoint)
        vehicle.setRoadNetwork(secondLevel.getRoadNetwork())

        // Check the vehicle values and the point association.
        assertSame(vehicleType, vehicle.getType())
        assertSame(newCurrentPoint, vehicle.getCurrentPoint())
        assertEquals("blue", vehicle.getColor())
        assertEquals(1, vehicle.getId())
        assertEquals(listOf(targetPoint), vehicle.getPath())
        assertSame(newPoint, vehicle.getPoint())
        assertNull(currentPoint.getVehicle())
        assertSame(vehicle, newPoint.getVehicle())

        // Check that the RoadNetwork association is updated on both sides.
        assertTrue(!level.getRoadNetwork().getVehicles().contains(vehicle))
        assertEquals(listOf(vehicle), secondLevel.getRoadNetwork().getVehicles())
        assertSame(secondLevel.getRoadNetwork(), vehicle.getRoadNetwork())

        // Create another vehicle with a path to test movement with update.
        val movingVehicle = Vehicle(
            type = testType("blue"),
            currentPoint = Point(0.0, 0.0, 0, graph),
            color = "red",
            id = 2,
            roadNetwork = secondLevel.getRoadNetwork(),
            path = mutableListOf(Point(10.0, 0.0, 0, graph)),
            initialSpeed = 10.0
        )

        repeat(15) { movingVehicle.update() }

        // Check that update moves the vehicle along its path without reaching the target.
        assertEquals(2.5, movingVehicle.getCurrentPosition().x, 0.0001)
        assertEquals(0.0, movingVehicle.getCurrentPosition().y)
        assertEquals(1, movingVehicle.getPath().size)

        repeat(46) { movingVehicle.update() }

        // Check that update reaches the target and consumes the waypoint.
        assertEquals(10.0, movingVehicle.getCurrentPosition().x, 0.0001)
        assertEquals(0.0, movingVehicle.getCurrentPosition().y)
        assertEquals(emptyList(), movingVehicle.getPath())
    }

    @Test
    fun pointTest() {
        // Create a point in one graph and a vehicle that can be assigned to that point.
        val oldGraph = Graph()
        val newGraph = Graph()
        val point = Point(5.0, 5.0, 0, oldGraph)
        val target = Point(8.0, 9.0, 0, oldGraph)
        val level = createTestLevel(
            id = 10,
            description = "Level for point"
        )
        val vehicle = Vehicle(
            type = testType("blue"),
            currentPoint = point,
            color = "yellow",
            id = 3,
            roadNetwork = level.getRoadNetwork()
        )

        // Move the point to another graph and attach/detach a vehicle.
        oldGraph.addPoint(point)
        point.setGraph(newGraph)
        point.setVehicle(vehicle)
        point.setVehicle(null)
        point.setEdge(null)
        val interpolatedPoint = point.interpolateTo(target, 0.5)

        // Check the point values and the graph association.
        assertEquals(5.0, point.getX())
        assertEquals(5.0, point.getY())
        assertSame(newGraph, point.getGraph())
        assertTrue(!oldGraph.getPoints().contains(point))
        assertTrue(newGraph.getPoints().contains(point))

        // Check simple point functions and setters.
        assertEquals(5.0, point.distanceTo(target))
        assertEquals(6.5, interpolatedPoint.getX())
        assertEquals(7.0, interpolatedPoint.getY())
        assertNull(point.getEdge())

        // Check that detaching the vehicle clears both sides of the association.
        assertNull(point.getVehicle())
        assertNull(vehicle.getPoint())
    }

    @Test
    fun edgeTest() {
        // Create an edge with initial endpoints in one graph.
        val oldGraph = Graph()
        val newGraph = Graph()
        val start = Point(0.0, 0.0, 0, oldGraph)
        val end = Point(10.0, 0.0, 0, oldGraph)
        val newStart = Point(1.0, 1.0, 0, oldGraph)
        val newEnd = Point(11.0, 1.0, 0, oldGraph)
        val edge = Edge(
            startPoint = start,
            endPoint = end,
            weight = 10.0,
            graph = oldGraph
        )

        // Move the edge to new endpoints and another graph.
        oldGraph.addEdge(edge)
        edge.setStartPoint(newStart)
        edge.setEndPoint(newEnd)
        edge.setGraph(newGraph)

        // Check the edge values and the endpoint associations.
        assertSame(newStart, edge.getStartPoint())
        assertSame(newEnd, edge.getEndPoint())
        assertEquals(10.0, edge.getWeight())
        assertSame(newGraph, edge.getGraph())
        assertNull(start.getEdge())
        assertNull(end.getEdge())
        assertSame(edge, newStart.getEdge())
        assertSame(edge, newEnd.getEdge())

        // Check that moving the edge to another graph updates both graph edge lists.
        assertTrue(!oldGraph.getEdges().contains(edge))
        assertTrue(newGraph.getEdges().contains(edge))
    }

    @Test
    fun sourceTest() {
        // Create a source and change its spawn count.
        val graph = Graph()
        val source = Source(
            x = 1.0,
            y = 2.0,
            elevation = 0,
            direction = 180.0,
            spawnCount = 3,
            graph = graph,
            vehicleSpawnQueue = mutableListOf()
        )

        source.setSpawnCount(5)

        // Check all source-specific values and the inherited graph association.
        assertEquals(1.0, source.getX())
        assertEquals(2.0, source.getY())
        assertEquals(180.0, source.getDirection())
        assertEquals(5, source.getSpawnCount())
        assertSame(graph, source.getGraph())
    }

    @Test
    fun sinkTest() {
        // Create a sink and change its received count.
        val graph = Graph()
        val sink = Sink(
            x = 10.0,
            y = 20.0,
            elevation = 0,
            color = "red",
            receivedCount = 4,
            graph = graph
        )

        sink.setReceivedCount(6)

        // Check all sink-specific values and the inherited graph association.
        assertEquals(10.0, sink.getX())
        assertEquals(20.0, sink.getY())
        assertEquals("red", sink.getColor())
        assertEquals(6, sink.getReceivedCount())
        assertSame(graph, sink.getGraph())
    }
    @Test
    fun vehicleTypeTest() {
        // Create a vehicle type with speed, name, and acceleration.
        val vehicleType = testType("blue")

        // Check all vehicle type values.
        assertEquals(36.0, vehicleType.getMaxSpeed())
        assertEquals("Car", vehicleType.getName())
        assertEquals(36.0, vehicleType.getMaxAcceleration())
    }
}
private fun testType(color: String): VehicleType{
    return VehicleType(
        "Car",
        4.0,
        color,
        36.0,
        36.0,
        30.0,
        1.0
    )
}
