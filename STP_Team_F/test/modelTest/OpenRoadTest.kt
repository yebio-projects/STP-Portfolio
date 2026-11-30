package modelTest

import model.Edge
import model.Graph
import model.Point
import model.Sink
import model.Source
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OpenRoadTest {

    // Helper
    private fun makeSource(graph: Graph) = Source(
        x = 0.0, y = 0.0, elevation = 0, direction = 0.0, spawnCount = 0,
        vehicleSpawnQueue = mutableListOf(), graph = graph
    )

    private fun makeSink(x: Double, graph: Graph) = Sink(
        x = x, y = 0.0, elevation = 0, color = "red",
        receivedCount = 5, graph = graph
    )

    // Leerer Graph → keine Sackgassen
    @Test
    fun emptyGraphHasNoDeadEnds() {
        val graph = Graph()
        assertTrue(graph.getOpenRoads(emptyList(), emptyList(), Double.MAX_VALUE).isEmpty())
    }

    // Einzelner isolierter Punkt ohne Edges → Sackgasse
    @Test
    fun isolatedPointIsDeadEnd() {
        val graph = Graph()
        val isolated = Point(10.0, 10.0, 0, graph)
        assertTrue(graph.getOpenRoads(emptyList(), emptyList(), Double.MAX_VALUE).contains(isolated))
    }

    // Lineare Straße A→B→C: C hat keine weiterführende Edge → Sackgasse
    @Test
    fun endOfLinearRoadIsDeadEnd() {
        val graph = Graph()
        val a = Point(0.0, 0.0, 0, graph)
        val b = Point(10.0, 0.0, 0, graph)
        val c = Point(20.0, 0.0, 0, graph)
        graph.addEdge(Edge(a, b, 10.0, graph))
        graph.addEdge(Edge(b, c, 10.0, graph))

        val deadEnds = graph.getOpenRoads(emptyList(), emptyList(), Double.MAX_VALUE)
        assertTrue(deadEnds.contains(c))
    }

    // Mittelpunkt einer Kette ist keine Sackgasse
    @Test
    fun middleOfLinearRoadIsNotDeadEnd() {
        val graph = Graph()
        val a = Point(0.0, 0.0, 0, graph)
        val b = Point(10.0, 0.0, 0, graph)
        val c = Point(20.0, 0.0, 0, graph)
        graph.addEdge(Edge(a, b, 10.0, graph))
        graph.addEdge(Edge(b, c, 10.0, graph))

        assertFalse(graph.getOpenRoads(emptyList(), emptyList(), Double.MAX_VALUE).contains(b))
    }

    // Startpunkt einer Kette (nur eine Edge) → Sackgasse
    @Test
    fun startOfLinearRoadIsDeadEnd() {
        val graph = Graph()
        val a = Point(0.0, 0.0, 0, graph)
        val b = Point(10.0, 0.0, 0, graph)
        val c = Point(20.0, 0.0, 0, graph)
        graph.addEdge(Edge(a, b, 10.0, graph))
        graph.addEdge(Edge(b, c, 10.0, graph))

        assertTrue(graph.getOpenRoads(emptyList(), emptyList(), Double.MAX_VALUE).contains(a))
    }

    // Geschlossene Schleife → keine Sackgassen
    @Test
    fun closedLoopHasNoDeadEnds() {
        val graph = Graph()
        val a = Point(0.0, 0.0, 0, graph)
        val b = Point(10.0, 0.0, 0, graph)
        val c = Point(10.0, 10.0, 0, graph)
        graph.addEdge(Edge(a, b, 10.0, graph))
        graph.addEdge(Edge(b, c, 10.0, graph))
        graph.addEdge(Edge(c, a, 10.0, graph))

        assertTrue(graph.getOpenRoads(emptyList(), emptyList(), Double.MAX_VALUE).isEmpty())
    }

    // Verzweigung: Ast-Endpunkte sind Sackgassen, Kreuzung nicht
    @Test
    fun branchTipsAreDeadEndsButJunctionIsNot() {
        val graph = Graph()
        val junction = Point(10.0, 10.0, 0, graph)
        val tip1 = Point(0.0, 10.0, 0, graph)
        val tip2 = Point(20.0, 10.0, 0, graph)
        val tip3 = Point(10.0, 20.0, 0, graph)
        graph.addEdge(Edge(tip1, junction, 10.0, graph))
        graph.addEdge(Edge(junction, tip2, 10.0, graph))
        graph.addEdge(Edge(junction, tip3, 10.0, graph))

        val deadEnds = graph.getOpenRoads(emptyList(), emptyList(), Double.MAX_VALUE)
        assertTrue(deadEnds.contains(tip1))
        assertTrue(deadEnds.contains(tip2))
        assertTrue(deadEnds.contains(tip3))
        assertFalse(deadEnds.contains(junction))
    }

    // Alle Sackgassen einer Verzweigung werden erkannt
    @Test
    fun allDeadEndsAreDetected() {
        val graph = Graph()
        val junction = Point(10.0, 10.0, 0, graph)
        val tip1 = Point(0.0, 10.0, 0, graph)
        val tip2 = Point(20.0, 10.0, 0, graph)
        val tip3 = Point(10.0, 20.0, 0, graph)
        graph.addEdge(Edge(tip1, junction, 10.0, graph))
        graph.addEdge(Edge(junction, tip2, 10.0, graph))
        graph.addEdge(Edge(junction, tip3, 10.0, graph))

        assertEquals(3, graph.getOpenRoads(emptyList(), emptyList(), Double.MAX_VALUE).size)
    }

    // Kreuzung mit nur ausgehenden Kanten ist keine Sackgasse
    @Test
    fun junctionWithOnlyOutgoingEdgesIsNotDeadEnd() {
        val graph = Graph()
        val junction = Point(10.0, 10.0, 0, graph)
        val a = Point(0.0, 10.0, 0, graph)
        val b = Point(20.0, 10.0, 0, graph)
        val c = Point(10.0, 20.0, 0, graph)
        graph.addEdge(Edge(junction, a, 10.0, graph))
        graph.addEdge(Edge(junction, b, 10.0, graph))
        graph.addEdge(Edge(junction, c, 10.0, graph))

        assertFalse(graph.getOpenRoads(emptyList(), emptyList(), Double.MAX_VALUE).contains(junction))
    }

    // Kreuzung mit nur eingehenden Kanten ist keine Sackgasse
    @Test
    fun junctionWithOnlyIncomingEdgesIsNotDeadEnd() {
        val graph = Graph()
        val junction = Point(10.0, 10.0, 0, graph)
        val a = Point(0.0, 10.0, 0, graph)
        val b = Point(20.0, 10.0, 0, graph)
        val c = Point(10.0, 20.0, 0, graph)
        graph.addEdge(Edge(a, junction, 10.0, graph))
        graph.addEdge(Edge(b, junction, 10.0, graph))
        graph.addEdge(Edge(c, junction, 10.0, graph))

        assertFalse(graph.getOpenRoads(emptyList(), emptyList(), Double.MAX_VALUE).contains(junction))
    }

    // Source wird nicht als Sackgasse gewertet
    @Test
    fun sourceIsNotADeadEnd() {
        val graph = Graph()
        val source = makeSource(graph)
        val a = Point(10.0, 0.0, 0, graph)
        graph.addEdge(Edge(source, a, 10.0, graph))

        assertFalse(graph.getOpenRoads(listOf(source), emptyList(), Double.MAX_VALUE).contains(source))
    }

    // Sink wird nicht als Sackgasse gewertet
    @Test
    fun sinkIsNotADeadEnd() {
        val graph = Graph()
        val a = Point(0.0, 0.0, 0, graph)
        val sink = makeSink(10.0, graph)
        graph.addEdge(Edge(a, sink, 10.0, graph))

        assertFalse(graph.getOpenRoads(emptyList(), listOf(sink), Double.MAX_VALUE).contains(sink))
    }

    // Vollständig verbundene Straße Source→A→Sink: kein Punkt ist Sackgasse
    @Test
    fun fullPathFromSourceToSinkHasNoDeadEnds() {
        val graph = Graph()
        val source = makeSource(graph)
        val a = Point(10.0, 0.0, 0, graph)
        val sink = makeSink(20.0, graph)
        graph.addEdge(Edge(source, a, 10.0, graph))
        graph.addEdge(Edge(a, sink, 10.0, graph))

        assertTrue(graph.getOpenRoads(listOf(source), listOf(sink), Double.MAX_VALUE).isEmpty())
    }

    // Seitenast neben einer gültigen Route ist Sackgasse
    @Test
    fun deadEndBranchNextToValidPathIsDetected() {
        val graph = Graph()
        val source = makeSource(graph)
        val junction = Point(10.0, 0.0, 0, graph)
        val deadTip = Point(10.0, 10.0, 0, graph)
        val sink = makeSink(20.0, graph)
        graph.addEdge(Edge(source, junction, 10.0, graph))
        graph.addEdge(Edge(junction, deadTip, 10.0, graph))   // Sackgasse
        graph.addEdge(Edge(junction, sink, 10.0, graph))       // gültiger Pfad

        val deadEnds = graph.getOpenRoads(listOf(source), listOf(sink), Double.MAX_VALUE)
        assertTrue(deadEnds.contains(deadTip))
        assertFalse(deadEnds.contains(junction))
        assertFalse(deadEnds.contains(sink))
    }
}
