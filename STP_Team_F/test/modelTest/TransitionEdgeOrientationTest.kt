package modelTest

import model.Edge
import model.Graph
import model.Point
import model.Transition
import kotlin.test.Test
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.test.assertFalse

class TransitionEdgeOrientationTest {

    @Test
    fun receivingTransitionOrientsEdgeAwayFromTransition() {
        val graph = Graph()

        val transition = Transition(
            x = 0.0,
            y = 0.0,
            graph = graph,
            isSending = false,
            fromField = "field-b",
            toField = "field-a",
            nodeId = "transition-1"
        )

        val firstRoadPoint = Point(
            x = 10.0,
            y = 0.0,
            elevation = 0,
            graph = graph
        )

        val edge = Edge(
            startPoint = firstRoadPoint,
            endPoint = transition,
            weight = 10.0,
            graph = graph
        )

        graph.addEdge(edge)

        graph.orientEdgesFromSources(
            sources = emptyList(),
            sinks = emptyList(),
            transitions = listOf(transition)
        )

        assertSame(transition, edge.getStartPoint())
        assertSame(firstRoadPoint, edge.getEndPoint())
    }

    @Test
    fun sendingTransitionOrientsEdgeTowardTransition() {
        val graph = Graph()

        val transition = Transition(
            x = 10.0,
            y = 0.0,
            graph = graph,
            isSending = true,
            fromField = "field-a",
            toField = "field-b",
            nodeId = "transition-2"
        )

        val roadPoint = Point(
            x = 0.0,
            y = 0.0,
            elevation = 0,
            graph = graph
        )

        val edge = Edge(
            startPoint = transition,
            endPoint = roadPoint,
            weight = 10.0,
            graph = graph
        )

        graph.addEdge(edge)

        graph.orientEdgesFromSources(
            sources = emptyList(),
            sinks = emptyList(),
            transitions = listOf(transition)
        )

        assertSame(roadPoint, edge.getStartPoint())
        assertSame(transition, edge.getEndPoint())
    }

    @Test
    fun twoReceivingTransitionsConnectedAreInvalid() {
        val graph = Graph()

        val left = Transition(
            x = 0.0,
            y = 0.0,
            graph = graph,
            isSending = false,
            fromField = "field-b",
            toField = "field-a",
            nodeId = "left"
        )

        val middle = Point(10.0, 0.0, 0, graph)

        val right = Transition(
            x = 20.0,
            y = 0.0,
            graph = graph,
            isSending = false,
            fromField = "field-c",
            toField = "field-a",
            nodeId = "right"
        )

        graph.addEdge(Edge(left, middle, 10.0, graph))
        graph.addEdge(Edge(middle, right, 10.0, graph))

        assertTrue(
            graph.hasInvalidTransitionConnection(listOf(left, right))
        )
    }

    @Test
    fun twoSendingTransitionsConnectedAreInvalid() {
        val graph = Graph()

        val left = Transition(
            x = 0.0,
            y = 0.0,
            graph = graph,
            isSending = true,
            fromField = "field-a",
            toField = "field-b",
            nodeId = "left"
        )

        val middle = Point(10.0, 0.0, 0, graph)

        val right = Transition(
            x = 20.0,
            y = 0.0,
            graph = graph,
            isSending = true,
            fromField = "field-a",
            toField = "field-c",
            nodeId = "right"
        )

        graph.addEdge(Edge(left, middle, 10.0, graph))
        graph.addEdge(Edge(middle, right, 10.0, graph))

        assertTrue(
            graph.hasInvalidTransitionConnection(listOf(left, right))
        )
    }

    @Test
    fun receivingAndSendingTransitionConnectedAreValid() {
        val graph = Graph()

        val receiving = Transition(
            x = 0.0,
            y = 0.0,
            graph = graph,
            isSending = false,
            fromField = "field-b",
            toField = "field-a",
            nodeId = "receiving"
        )

        val middle = Point(10.0, 0.0, 0, graph)

        val sending = Transition(
            x = 20.0,
            y = 0.0,
            graph = graph,
            isSending = true,
            fromField = "field-a",
            toField = "field-c",
            nodeId = "sending"
        )

        graph.addEdge(Edge(receiving, middle, 10.0, graph))
        graph.addEdge(Edge(middle, sending, 10.0, graph))

        assertFalse(
            graph.hasInvalidTransitionConnection(
                listOf(receiving, sending)
            )
        )
    }

    @Test
    fun emptyTransitionListIsValid() {
        val graph = Graph()

        assertFalse(
            graph.hasInvalidTransitionConnection(emptyList())
        )
    }

    @Test
    fun singleTransitionIsValid() {
        val graph = Graph()

        val transition = Transition(
            x = 0.0,
            y = 0.0,
            graph = graph,
            isSending = true,
            fromField = "field-a",
            toField = "field-b",
            nodeId = "single"
        )

        val road = Point(10.0, 0.0, 0, graph)
        graph.addEdge(Edge(transition, road, 10.0, graph))

        assertFalse(
            graph.hasInvalidTransitionConnection(listOf(transition))
        )
    }

    @Test
    fun twoSendingTransitionsNotConnectedAreValid() {
        val graph = Graph()

        val left = Transition(
            x = 0.0,
            y = 0.0,
            graph = graph,
            isSending = true,
            fromField = "field-a",
            toField = "field-b",
            nodeId = "left"
        )

        val right = Transition(
            x = 20.0,
            y = 0.0,
            graph = graph,
            isSending = true,
            fromField = "field-a",
            toField = "field-c",
            nodeId = "right"
        )

        // Each transition connects to its own isolated road — no path between them
        graph.addEdge(Edge(left, Point(5.0, 0.0, 0, graph), 5.0, graph))
        graph.addEdge(Edge(right, Point(25.0, 0.0, 0, graph), 5.0, graph))

        assertFalse(
            graph.hasInvalidTransitionConnection(listOf(left, right))
        )
    }

    @Test
    fun twoSendingTransitionsConnectedThroughIntersectionAreValid() {
        val graph = Graph()

        val left = Transition(
            x = 0.0,
            y = 0.0,
            graph = graph,
            isSending = true,
            fromField = "field-a",
            toField = "field-b",
            nodeId = "left"
        )

        val intersection = Point(10.0, 0.0, 0, graph)

        val right = Transition(
            x = 20.0,
            y = 0.0,
            graph = graph,
            isSending = true,
            fromField = "field-a",
            toField = "field-c",
            nodeId = "right"
        )

        // Third arm gives the middle point 3 edges → qualifies as intersection
        val sideRoad = Point(10.0, 10.0, 0, graph)

        graph.addEdge(Edge(left, intersection, 10.0, graph))
        graph.addEdge(Edge(intersection, right, 10.0, graph))
        graph.addEdge(Edge(intersection, sideRoad, 10.0, graph))

        // BFS stops at the intersection and never reaches right
        assertFalse(
            graph.hasInvalidTransitionConnection(listOf(left, right))
        )
    }
}
