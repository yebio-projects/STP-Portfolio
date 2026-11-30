package scenes

import model.Graph
import model.Level
import model.Sink
import model.Source

fun createSceneTestData(): Pair<Graph, Level> {
    val graph = Graph()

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

    val sink = Sink(
        1.0,
        0.0,
        0,
        "red",
        0,
        graph
    )

    val level = Level(
        1,
        "Test Level",
        listOf(sink),
        source
    )

    return graph to level
}
