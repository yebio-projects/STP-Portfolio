package modelTest

import model.Edge
import model.Graph
import model.Point
import model.Sink
import model.Source
import model.Transition
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue


class UnconnectedEndpointTest {

    @Test
    fun getUnconnectedEndpointsReturnsEmptyForFullyConnectedGraph() {
        val graph = Graph()
        val source = Source(
            x = 0.0, y = 0.0, elevation = 0, direction = 0.0,
            spawnCount = 0, graph = graph,
            vehicleSpawnQueue = mutableListOf()
        )
        val roadA = Point(1.0, 0.0, 0, graph)
        val roadB = Point(5.0, 0.0, 0, graph)
        val sink = Sink(x = 6.0, y = 0.0, elevation = 0, color = "red", receivedCount = 0, graph = graph)
        graph.addEdge(Edge(roadA, roadB, 4.0, graph))

        val (unconnectedSources, unreachableSinks) = graph.getUnconnectedEndpoints(listOf(source), listOf(sink))

        assertTrue(unconnectedSources.isEmpty())
        assertTrue(unreachableSinks.isEmpty())
    }

    @Test
    fun getUnconnectedEndpointsDetectsSourceWithNoPathToAnySink() {
        val graph = Graph()
        // Source near roadA, which is the directed edge's start — can reach the sink
        val connectedSource = Source(
            x = 0.0, y = 0.0, elevation = 0, direction = 0.0,
            spawnCount = 0, graph = graph,
            vehicleSpawnQueue = mutableListOf()
        )
        // Source near roadB, which is the directed edge's end — no outgoing edges, cannot reach the sink
        val disconnectedSource = Source(
            x = 7.0, y = 0.0, elevation = 0, direction = 0.0,
            spawnCount = 0, graph = graph,
            vehicleSpawnQueue = mutableListOf()
        )
        val roadA = Point(1.0, 0.0, 0, graph)
        val roadB = Point(5.0, 0.0, 0, graph)
        val sink = Sink(x = 0.5, y = 0.0, elevation = 0, color = "red", receivedCount = 0, graph = graph)
        graph.addEdge(Edge(roadA, roadB, 4.0, graph))

        val (unconnectedSources, unreachableSinks) = graph.getUnconnectedEndpoints(
            listOf(connectedSource, disconnectedSource), listOf(sink)
        )

        assertEquals(listOf(disconnectedSource), unconnectedSources)
        assertTrue(unreachableSinks.isEmpty())
        assertTrue { unconnectedSources.size == 1 }
    }

    @Test
    fun getUnconnectedEndpointsDetectsSinkNotReachableFromAnySource() {
        val graph = Graph()
        val source = Source(
            x = 0.0, y = 0.0, elevation = 0, direction = 0.0,
            spawnCount = 0, graph = graph, vehicleSpawnQueue = mutableListOf()
        )
        val roadA = Point(1.0, 0.0, 0, graph)
        val roadB = Point(5.0, 0.0, 0, graph)
        // Separate disconnected road segment — source cannot navigate there
        val roadC = Point(1.0, 10.0, 0, graph)
        val roadD = Point(5.0, 10.0, 0, graph)
        val reachableSink = Sink(x = 6.0, y = 0.0, elevation = 0, color = "red", receivedCount = 0, graph = graph)
        val unreachableSink = Sink(x = 0.0, y = 10.0, elevation = 0, color = "blue", receivedCount = 0, graph = graph)
        graph.addEdge(Edge(roadA, roadB, 4.0, graph))
        graph.addEdge(Edge(roadC, roadD, 4.0, graph))

        val (unconnectedSources, unreachableSinks) = graph.getUnconnectedEndpoints(
            listOf(source), listOf(reachableSink, unreachableSink)
        )

        assertTrue(unconnectedSources.isEmpty())
        assertEquals(listOf(unreachableSink), unreachableSinks)
        assertTrue { unreachableSinks.size == 1 }
    }

    @Test
    fun getUnconnectedEndpointsTreatsTransitionsAsValidTargetsForSources() {
        val graph = Graph()
        val source = Source(
            x = 0.0, y = 0.0, elevation = 0, direction = 0.0,
            spawnCount = 0, graph = graph,
            vehicleSpawnQueue = mutableListOf()
        )
        val roadA = Point(1.0, 0.0, 0, graph)
        val roadB = Point(5.0, 0.0, 0, graph)
        val transition = Transition(
            x = 9.0,
            y = 0.0,
            graph = graph,
            isSending = true,
            fromField = "field-a",
            toField = "field-b",
            nodeId = "transition-1"
        )
        graph.addEdge(Edge(roadA, roadB, 4.0, graph))
        graph.addEdge(Edge(roadB, transition, 4.0, graph))

        val (unconnectedSources, unreachableSinks) = graph.getUnconnectedEndpoints(
            listOf(source),
            emptyList(),
            listOf(transition)
        )

        assertTrue(unconnectedSources.isEmpty())
        assertTrue(unreachableSinks.isEmpty())
    }

}
