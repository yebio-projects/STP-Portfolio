package modelTest

import model.Edge
import model.Graph
import model.Point
import model.Source
import model.Sink
import service.camera.TableEdge
import service.camera.TransitionDetector
import service.server.FieldCoordinate
import service.server.ServerField
import service.server.ServerTransition
import service.server.TransitionPoint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ServerTransitionDetectionTest {
    private fun field(id: String, x: Int, y: Int, active: Boolean): ServerField =
        ServerField(
            fieldId = id,
            active = active,
            coordinate = FieldCoordinate(x, y),
            parentWorldId = "world-1"
        )

    private fun graphWithRoadEnd(x: Double, y: Double, elevation: Int = 0): Pair<Graph, Point> {
        val graph = Graph()
        val start = Point(40.0, y, elevation, graph)
        val end = Point(x, y, elevation, graph)
        graph.addEdge(Edge(start, end, start.distanceTo(end), graph))
        return graph to end
    }

    @Test
    fun detectsDeadEndAtEdgeWhenNeighborOnThatSideIsActive() {
        val current = field("field-left", 0, 0, active = true)
        val right = field("field-right", 100, 0, active = true)
        val (graph, _) = graphWithRoadEnd(89.2, 25.0, elevation = 1)

        val required = TransitionDetector().detectRequiredTransitions(
            graph = graph,
            sources = emptyList(),
            sinks = emptyList(),
            currentField = current,
            worldFields = listOf(current, right)
        )

        assertEquals(1, required.size)
        assertEquals("field-left", required.single().fromFieldId)
        assertEquals("field-right", required.single().toFieldId)
        assertEquals(TransitionPoint(1.0, 0.5), required.single().coordinate)
        assertEquals(TableEdge.RIGHT, required.single().currentFieldEdge)
        assertEquals(1, required.single().level)
    }

    @Test
    fun doesNotDetectPointThatIsNotADeadEnd() {
        val current = field("field-left", 0, 0, active = true)
        val right = field("field-right", 100, 0, active = true)
        val graph = Graph()
        val edgePoint = Point(89.5, 25.0, 0, graph)
        val first = Point(40.0, 20.0, 0, graph)
        val second = Point(40.0, 30.0, 0, graph)
        graph.addEdge(Edge(first, edgePoint, first.distanceTo(edgePoint), graph))
        graph.addEdge(Edge(second, edgePoint, second.distanceTo(edgePoint), graph))

        val required = TransitionDetector().detectRequiredTransitions(
            graph, emptyList(), emptyList(), current, listOf(current, right)
        )

        assertTrue(required.isEmpty())
    }

    @Test
    fun doesNotDetectRoadEndNearSource() {
        val current = field("field-left", 0, 0, active = true)
        val right = field("field-right", 100, 0, active = true)
        val (graph, _) = graphWithRoadEnd(89.2, 25.0)
        val source = Source(
            x = 89.0,
            y = 25.0,
            elevation = 0,
            direction = 0.0,
            spawnCount = 0,
            graph = graph,
            vehicleSpawnQueue = mutableListOf()
        )

        val required = TransitionDetector().detectRequiredTransitions(
            graph, listOf(source), emptyList(), current, listOf(current, right)
        )

        assertTrue(required.isEmpty())
    }

    @Test
    fun doesNotDetectRoadEndNearSink() {
        val current = field("field-left", 0, 0, active = true)
        val right = field("field-right", 100, 0, active = true)
        val (graph, _) = graphWithRoadEnd(89.2, 25.0)
        val sink = Sink(
            x = 89.0,
            y = 25.0,
            elevation = 0,
            color = "red",
            receivedCount = 0,
            graph = graph
        )

        val required = TransitionDetector().detectRequiredTransitions(
            graph, emptyList(), listOf(sink), current, listOf(current, right)
        )

        assertTrue(required.isEmpty())
    }

    @Test
    fun doesNotDetectRoadEndAwayFromTableEdge() {
        val current = field("field-left", 0, 0, active = true)
        val right = field("field-right", 100, 0, active = true)
        val (graph, _) = graphWithRoadEnd(80.0, 25.0)

        val required = TransitionDetector().detectRequiredTransitions(
            graph, emptyList(), emptyList(), current, listOf(current, right)
        )

        assertTrue(required.isEmpty())
    }

    @Test
    fun requiresActiveNeighborOnTheDetectedSide() {
        val current = field("field-current", 0, 0, active = true)
        val right = field("field-right", 100, 0, active = false)
        val top = field("field-top", 0, 100, active = true)
        val (graph, _) = graphWithRoadEnd(89.2, 25.0)

        val required = TransitionDetector().detectRequiredTransitions(
            graph, emptyList(), emptyList(), current, listOf(current, right, top)
        )

        assertTrue(required.isEmpty())
    }

    @Test
    fun usesCoordinateRelativeToCanonicalFromField() {
        val left = field("field-left", 0, 0, active = true)
        val current = field("field-right", 100, 0, active = true)
        val (graph, _) = graphWithRoadEnd(0.8, 20.0)

        val required = TransitionDetector().detectRequiredTransitions(
            graph, emptyList(), emptyList(), current, listOf(left, current)
        ).single()

        assertEquals("field-left", required.fromFieldId)
        assertEquals("field-right", required.toFieldId)
        assertEquals(TransitionPoint(1.0, 0.6), required.coordinate)
        assertEquals(TableEdge.LEFT, required.currentFieldEdge)
    }

    @Test
    fun matchesNearbyExistingTransitionOnlyWhenEndpointsMatchExactly() {
        val current = field("field-left", 0, 0, active = true)
        val right = field("field-right", 100, 0, active = true)
        val (graph, _) = graphWithRoadEnd(89.2, 25.0)
        val nearby = ServerTransition(
            nodeId = "transition-old",
            fromFieldId = "field-left",
            toFieldId = "field-right",
            coordinate = TransitionPoint(1.0, 0.52),
            biDirectionalWay = true,
            level = 0
        )
        val required = TransitionDetector().detectRequiredTransitions(
            graph,
            emptyList(),
            emptyList(),
            current,
            listOf(current, right),
            existingTransitions = listOf(nearby)
        ).single()
        val reversed = nearby.copy(
            fromFieldId = "field-right",
            toFieldId = "field-left"
        )

        assertTrue(required.matches(nearby))
        assertEquals("transition-old", required.reusedTransition?.nodeId)
        assertTrue(!required.matches(reversed))
    }
}
